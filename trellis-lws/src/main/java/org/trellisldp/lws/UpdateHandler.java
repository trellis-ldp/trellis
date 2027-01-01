/*
 * Copyright (c) Aaron Coburn and individual contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.trellisldp.lws;

import static jakarta.ws.rs.HttpMethod.PATCH;
import static jakarta.ws.rs.HttpMethod.PUT;
import static jakarta.ws.rs.core.HttpHeaders.IF_MATCH;
import static jakarta.ws.rs.core.HttpHeaders.IF_UNMODIFIED_SINCE;
import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static jakarta.ws.rs.core.Response.Status.REQUEST_ENTITY_TOO_LARGE;
import static jakarta.ws.rs.core.Response.noContent;
import static java.util.function.Predicate.not;
import static java.util.stream.Collectors.toSet;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_PRECONDITION_REQUIRED;
import static org.trellisldp.http.impl.HttpUtils.checkConditions;
import static org.trellisldp.http.impl.HttpUtils.checkRequiredPreconditions;
import static org.trellisldp.http.impl.HttpUtils.unskolemizeTriples;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;

import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.GraphMemFactory;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.IOService;
import org.trellisldp.api.Linkset;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.Trellis;

/**
 * Changes the content, the description or the links of a resource.
 */
@ApplicationScoped
class UpdateHandler {

    /**
     * The configuration key for the maximum length of the Link headers for the links that clients add to a resource,
     * 4000 characters by default.
     */
    static final String CONFIG_LWS_LINKSET_MAX_LENGTH = "trellis.lws.linkset.max-length";

    static final int DEFAULT_LINKSET_MAX_LENGTH = 4000;

    // While a patch is applied, the JSON document can be larger than the Link headers, but not without a limit
    private static final long MAX_SERVER_LINKS_LENGTH = 10_000L;
    private static final long MAX_JSON_RATIO = 10L;

    @Inject
    ResourceService resourceService;

    @Inject
    IOService ioService;

    @Inject
    ChangeRecorder recorder;

    private final boolean preconditionRequired;
    private final int linksetMaxLength;

    /**
     * Create the handler from the configuration.
     */
    UpdateHandler() {
        this(getConfig().getOptionalValue(CONFIG_HTTP_PRECONDITION_REQUIRED, Boolean.class).orElse(Boolean.FALSE),
                getConfig().getOptionalValue(CONFIG_LWS_LINKSET_MAX_LENGTH, Integer.class)
                .orElse(DEFAULT_LINKSET_MAX_LENGTH));
    }

    /**
     * Create the handler.
     *
     * @param preconditionRequired whether a PUT request must have an If-Match or an If-Unmodified-Since header
     * @param linksetMaxLength the maximum length of the Link headers for the links that clients add to a resource
     */
    UpdateHandler(final boolean preconditionRequired, final int linksetMaxLength) {
        this.preconditionRequired = preconditionRequired;
        this.linksetMaxLength = linksetMaxLength;
    }

    /**
     * Replace the content, the description or the links of the resource.
     *
     * @param context the request
     * @param body the request body
     * @return the response
     */
    Response replace(final RequestContext context, final InputStream body) {
        final Resource resource = context.findResource();
        context.checkMethod(resource, PUT);
        final MultivaluedMap<String, String> headers = context.request().getHeaders();
        checkRequiredPreconditions(preconditionRequired, headers.getFirst(IF_MATCH),
                headers.getFirst(IF_UNMODIFIED_SINCE));
        final RequestEntity entity = new RequestEntity(context, body);
        if (context.path().type() == LwsPath.Type.LINKSET) {
            checkLinksetConditions(context, resource, ResourceLinks.get(context, resource).toJson());
            replaceLinks(context, resource, entity.readLinkset(getLinksetUrl(context)));
            return noContent().build();
        }

        checkConditions(context.request(), RequestContext.getEntityTag(resource), resource.getModified());
        if (context.path().type() == LwsPath.Type.RESOURCE) {
            // The content of a data resource is stored exactly as it is, whatever its media type
            replaceBinary(context, entity, resource);
        } else {
            final Lang syntax = entity.getSyntax(GetHandler.DESCRIPTION_SYNTAXES);
            if (syntax == null) {
                throw new NotSupportedException("The description of a resource must be Turtle or N-Triples");
            }
            storeRdf(context, entity, resource, entity.readTriples(context.getResourceUrl(), syntax), syntax);
        }
        return noContent().build();
    }

    /**
     * Apply an update command to the description of the resource, or a patch to its links.
     *
     * @param context the request
     * @param body the request body
     * @return the response
     */
    Response patch(final RequestContext context, final InputStream body) {
        final Resource resource = context.findResource();
        context.checkMethod(resource, PATCH);
        final RequestEntity entity = new RequestEntity(context, body);
        if (context.path().type() == LwsPath.Type.LINKSET) {
            final String current = ResourceLinks.get(context, resource).toJson();
            checkLinksetConditions(context, resource, current);
            replaceLinks(context, resource, entity.patchLinkset(current, getLinksetUrl(context),
                        MAX_SERVER_LINKS_LENGTH + MAX_JSON_RATIO * linksetMaxLength));
            return noContent().build();
        }

        checkConditions(context.request(), RequestContext.getEntityTag(resource), resource.getModified());
        final Lang syntax = entity.getSyntax(ioService.supportedUpdateSyntaxes());
        if (syntax == null) {
            throw new NotSupportedException("The media type of the update is not supported");
        }

        final Graph graph = GraphMemFactory.createDefaultGraph();
        getTriples(resource).stream().map(unskolemizeTriples(resourceService, context.baseUrl()))
            .forEach(graph::add);
        storeRdf(context, entity, resource, entity.update(graph, context.getResourceUrl(), syntax), Lang.TURTLE);
        return noContent().build();
    }

    private static String getLinksetUrl(final RequestContext context) {
        return context.addressing().getLinksetUrl(context.getResourceUrl());
    }

    private static void checkLinksetConditions(final RequestContext context, final Resource resource,
            final String linkset) {
        checkConditions(context.request(), RequestContext.getEntityTag(linkset), resource.getModified());
    }

    private void replaceLinks(final RequestContext context, final Resource resource, final Linkset linkset) {
        final Linkset links = ResourceLinks.getClientLinks(context, resource, linkset);
        // Every response with the resource has these headers, and many clients and proxies limit their size
        if (LinkHeaders.from(links, context.getResourceUrl()).mapToInt(String::length).sum() > linksetMaxLength) {
            throw new ClientErrorException("The linkset is too large", REQUEST_ENTITY_TOO_LARGE);
        }
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            final Resource current = lock(context, resource);
            copyGraphs(current, Set.of(Trellis.PreferUserManaged), dataset);
            store(context, current, Metadata.builder(current).linkset(links.linkset().isEmpty() ? null
                        : ResourceLinks.mapUrls(links, context::toInternal)), dataset);
        } finally {
            dataset.close();
        }
    }

    private void replaceBinary(final RequestContext context, final RequestEntity entity, final Resource resource) {
        final String contentType = entity.getContentType();
        final String mimeType = contentType != null ? contentType
            : resource.getBinaryMetadata().flatMap(BinaryMetadata::getMimeType).orElse(null);
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            entity.storeBinary(resource.getIdentifier(), mimeType, binary -> {
                final Resource current = lock(context, resource);
                copyGraphs(current, Set.of(Trellis.PreferUserManaged), dataset);
                store(context, current, Metadata.builder(current).binary(binary), dataset);
            });
        } finally {
            dataset.close();
        }
    }

    private void storeRdf(final RequestContext context, final RequestEntity entity, final Resource resource,
            final List<Triple> triples, final Lang syntax) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            triples.forEach(triple -> dataset.add(Quad.create(Trellis.PreferUserManaged, triple)));
            // The rules for a resource also apply to its description
            entity.checkConstraints(resource.getIdentifier(), context.getResourceUrl(), resource.getInteractionModel(),
                    dataset.getGraph(Trellis.PreferUserManaged), syntax);
            final Resource current = lock(context, resource);
            store(context, current, Metadata.builder(current), dataset);
        } finally {
            dataset.close();
        }
    }

    /**
     * Get the current state of the resource, just before changing it.
     *
     * <p>In a database, this locks the resource until the end of the transaction. Another request could have deleted or
     * changed the resource before that. Without this check, the update would restore a deleted resource or silently
     * undo the other change.
     */
    private Resource lock(final RequestContext context, final Resource resource) {
        resourceService.touch(resource.getIdentifier());
        final Resource current = context.getExisting(resource.getIdentifier());
        if (!getBinaryIdentifier(resource).equals(getBinaryIdentifier(current))
                || !resource.getLinkset().equals(current.getLinkset())
                || !Set.copyOf(getTriples(resource)).equals(Set.copyOf(getTriples(current)))) {
            throw new ClientErrorException("The resource conflicts with another request", CONFLICT);
        }
        return current;
    }

    private void store(final RequestContext context, final Resource current, final Metadata.Builder metadata,
            final DatasetGraph dataset) {
        // Storing a resource replaces all of its graphs, so keep the ones that this request does not change. The audit
        // log is separate: it only ever grows.
        copyGraphs(current, current.getMetadataGraphNames().stream().filter(not(Trellis.PreferAudit::equals))
                .collect(toSet()), dataset);
        resourceService.replace(metadata.agent(context.getSession().getAgent()).build(), dataset);
        recorder.updated(context, current.getIdentifier());
    }

    private static void copyGraphs(final Resource resource, final Set<Node> graphs, final DatasetGraph dataset) {
        try (final Stream<Quad> quads = resource.stream(graphs)) {
            quads.forEachOrdered(dataset::add);
        }
    }

    private static String getBinaryIdentifier(final Resource resource) {
        return resource.getBinaryMetadata().map(BinaryMetadata::getIdentifier).map(Node::getURI).orElse("");
    }

    private static List<Triple> getTriples(final Resource resource) {
        try (final Stream<Quad> quads = resource.stream(Trellis.PreferUserManaged)) {
            return quads.map(Quad::asTriple).toList();
        }
    }
}

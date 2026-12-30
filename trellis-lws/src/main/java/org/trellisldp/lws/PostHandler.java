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

import static jakarta.ws.rs.HttpMethod.POST;
import static jakarta.ws.rs.core.HttpHeaders.LINK;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.created;
import static jakarta.ws.rs.core.Response.status;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toSet;
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;

import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.jena.graph.Node;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.trellisldp.api.IOService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Creates a resource in a container.
 */
@ApplicationScoped
class PostHandler {

    // One header can hold several links
    private static final Pattern LINK_SEPARATOR = Pattern.compile(",\\s*(?=<)");

    private static final Set<String> CONTAINER_TYPES = Set.of(LDP.Container.getURI(), LDP.BasicContainer.getURI());
    private static final Set<String> SUPPORTED_TYPES = Set.of(LDP.Container.getURI(), LDP.BasicContainer.getURI(),
            LDP.RDFSource.getURI(), LDP.NonRDFSource.getURI(), LDP.Resource.getURI());

    @Inject
    ResourceService resourceService;

    @Inject
    IOService ioService;

    @Inject
    ChangeRecorder recorder;

    /**
     * Create the resource.
     *
     * @param context the request
     * @param body the request body
     * @return the response
     */
    Response create(final RequestContext context, final InputStream body) {
        final Resource parent = context.findResource();
        context.checkMethod(parent, POST);

        final RequestEntity entity = new RequestEntity(context, body);
        final String contentType = context.request().getContentType();
        final Lang syntax = entity.getSyntax(ioService.supportedReadSyntaxes());
        final Node model = getInteractionModel(context, syntax);
        final String url = context.addressing().getResourceUrl(context.getStorageUrl(), randomUUID());
        final Node identifier = resourceService.getResourceIdentifier(context.baseUrl(),
                url.substring(context.baseUrl().length()));

        if (LDP.NonRDFSource.equals(model)) {
            if (syntax != null) {
                throw new NotSupportedException("An RDF document cannot be stored as an ldp:NonRDFSource");
            }
            createBinary(context, entity, parent, identifier, contentType);
        } else {
            if (syntax == null && contentType != null) {
                throw new NotSupportedException("The content of this type of resource must be RDF");
            }
            createRdf(context, entity, parent, identifier, url, model, syntax != null ? syntax : Lang.TURTLE);
        }

        final ResponseBuilder builder = created(URI.create(url));
        ldpResourceTypes(model).forEach(type -> builder.link(type.getURI(), Link.TYPE));
        return builder.build();
    }

    private void createBinary(final RequestContext context, final RequestEntity entity, final Resource parent,
            final Node identifier, final String contentType) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            entity.storeBinary(identifier, contentType, binary -> store(context, parent,
                        Metadata.builder(identifier).interactionModel(LDP.NonRDFSource).binary(binary), dataset));
        } finally {
            dataset.close();
        }
    }

    private void createRdf(final RequestContext context, final RequestEntity entity, final Resource parent,
            final Node identifier, final String url, final Node model, final Lang syntax) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            entity.readTriples(url, syntax).forEach(triple ->
                    dataset.add(Quad.create(Trellis.PreferUserManaged, triple)));
            entity.checkConstraints(identifier, url, model, dataset.getGraph(Trellis.PreferUserManaged), syntax);
            store(context, parent, Metadata.builder(identifier).interactionModel(model), dataset);
        } finally {
            dataset.close();
        }
    }

    private void store(final RequestContext context, final Resource parent, final Metadata.Builder metadata,
            final DatasetGraph dataset) {
        // In a database, this locks the parent until the end of the transaction. The parent could have been deleted
        // before that, so check it again: a resource must always have a parent.
        resourceService.touch(parent.getIdentifier());
        final Resource container = context.getExisting(parent.getIdentifier());

        final Metadata md = metadata.container(parent.getIdentifier()).agent(context.getAgent()).build();
        resourceService.create(md, dataset);
        recorder.created(context, md.getIdentifier(), md.getInteractionModel());
        recorder.membersChanged(context, container);
    }

    /**
     * Get the type of the new resource from the Link headers, or from the media type if there are none.
     */
    private static Node getInteractionModel(final RequestContext context, final Lang syntax) {
        final Set<String> types = getRequestedTypes(context);
        final boolean container = types.stream().anyMatch(CONTAINER_TYPES::contains);
        final boolean rdf = types.contains(LDP.RDFSource.getURI());
        final boolean binary = types.contains(LDP.NonRDFSource.getURI());
        if (!SUPPORTED_TYPES.containsAll(types)) {
            throw new BadRequestException("Unsupported resource type", status(BAD_REQUEST)
                    .link(Trellis.UnsupportedInteractionModel.getURI(), LDP.constrainedBy.getURI()).build());
        } else if (binary && (container || rdf)) {
            throw new BadRequestException("The Link headers have conflicting resource types");
        } else if (container) {
            return LDP.BasicContainer;
        }
        return rdf || !binary && syntax != null ? LDP.RDFSource : LDP.NonRDFSource;
    }

    private static Set<String> getRequestedTypes(final RequestContext context) {
        final List<String> headers = context.request().getHeaders().getOrDefault(LINK, List.of());
        try {
            return headers.stream().flatMap(LINK_SEPARATOR::splitAsStream).map(Link::valueOf)
                .filter(link -> link.getRels().contains(Link.TYPE)).map(link -> link.getUri().toString())
                .filter(uri -> uri.startsWith(LDP.getNamespace())).collect(toSet());
        } catch (final IllegalArgumentException ex) {
            throw new BadRequestException("Invalid Link header", ex);
        }
    }
}

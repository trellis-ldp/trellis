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
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.created;
import static jakarta.ws.rs.core.Response.status;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toSet;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.http.impl.HttpUtils.constraintViolation;
import static org.trellisldp.http.impl.HttpUtils.isLdpType;
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;
import static org.trellisldp.http.impl.HttpUtils.skolemizeTriples;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.slf4j.Logger;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.ConstraintViolation;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Creates a resource in a container.
 */
final class PostHandler {

    private static final Logger LOGGER = getLogger(PostHandler.class);

    // One header can hold several links
    private static final Pattern LINK_SEPARATOR = Pattern.compile(",\\s*(?=<)");

    private static final Set<String> CONTAINER_TYPES = Set.of(LDP.Container.getURI(), LDP.BasicContainer.getURI());
    private static final Set<String> SUPPORTED_TYPES = Set.of(LDP.Container.getURI(), LDP.BasicContainer.getURI(),
            LDP.RDFSource.getURI(), LDP.NonRDFSource.getURI(), LDP.Resource.getURI());

    private final RequestContext context;
    private final InputStream entity;
    private final ResourceService resourceService;

    /**
     * Create a handler for one request.
     *
     * @param context the request
     * @param entity the request body
     */
    PostHandler(final RequestContext context, final InputStream entity) {
        this.context = context;
        this.entity = entity;
        this.resourceService = context.services().getResourceService();
    }

    /**
     * Create the resource.
     *
     * @return the response
     */
    Response create() {
        final Resource parent = context.findResource();
        context.checkMethod(parent, POST);

        final String contentType = context.request().getContentType();
        final Lang syntax = getRdfSyntax(contentType);
        final Node model = getInteractionModel(syntax);
        final String url = context.addressing().getResourceUrl(context.baseUrl(), randomUUID());
        final Node identifier = resourceService.getResourceIdentifier(context.baseUrl(),
                url.substring(context.baseUrl().length()));

        if (LDP.NonRDFSource.equals(model)) {
            if (syntax != null) {
                throw new NotSupportedException("An RDF document cannot be stored as an ldp:NonRDFSource");
            }
            createBinary(parent, identifier, contentType);
        } else {
            if (syntax == null && contentType != null) {
                throw new NotSupportedException("The content of this type of resource must be RDF");
            }
            createRdf(parent, identifier, url, model, syntax != null ? syntax : Lang.TURTLE);
        }

        final ResponseBuilder builder = created(URI.create(url));
        ldpResourceTypes(model).forEach(type -> builder.link(type.getURI(), Link.TYPE));
        return builder.build();
    }

    private void createBinary(final Resource parent, final Node identifier, final String contentType) {
        final BinaryService service = context.services().getBinaryService();
        final BinaryMetadata binary = BinaryMetadata.builder(createIRI(service.generateIdentifier(identifier)))
            .mimeType(contentType != null ? contentType : APPLICATION_OCTET_STREAM)
            .hints(context.request().getHeaders()).build();
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            // Store the content first, so that there is never a resource without its content
            service.setContent(binary, entity);
            store(parent, Metadata.builder(identifier).interactionModel(LDP.NonRDFSource).binary(binary), dataset);
        } catch (final RuntimeException ex) {
            purge(service, binary, ex);
            throw ex;
        } finally {
            dataset.close();
        }
    }

    private void createRdf(final Resource parent, final Node identifier, final String url, final Node model,
            final Lang syntax) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            readEntity(url, syntax).forEach(triple ->
                    dataset.add(Quad.create(Trellis.PreferUserManaged, triple)));
            checkConstraints(identifier, url, model, dataset.getGraph(Trellis.PreferUserManaged), syntax);
            store(parent, Metadata.builder(identifier).interactionModel(model), dataset);
        } finally {
            dataset.close();
        }
    }

    private void store(final Resource parent, final Metadata.Builder metadata, final DatasetGraph dataset) {
        // In a database, this locks the parent until the end of the transaction. The parent could have been deleted
        // before that, so check it again: a resource must always have a parent.
        resourceService.touch(parent.getIdentifier());
        final Resource container = context.getExisting(parent.getIdentifier());

        final ChangeRecorder recorder = new ChangeRecorder(context);
        final Metadata md = metadata.container(parent.getIdentifier()).agent(recorder.getAgent()).build();
        resourceService.create(md, dataset);
        recorder.created(md.getIdentifier(), md.getInteractionModel());
        recorder.membersChanged(container);
    }

    private List<Triple> readEntity(final String url, final Lang syntax) {
        try (final InputStream in = new ByteArrayInputStream(entity.readAllBytes());
                final Stream<Triple> triples = context.services().getIOService().read(in, syntax, url)) {
            // The server manages these triples
            return triples.filter(triple -> !isLdpType(triple) && !LDP.contains.equals(triple.getPredicate()))
                .map(skolemizeTriples(resourceService, context.baseUrl())).toList();
        } catch (final IOException ex) {
            // The message of an error may describe the implementation, so it is logged rather than returned
            LOGGER.debug("Error reading the request body: {}", ex.getMessage());
            throw new BadRequestException("Unable to read the request body", ex);
        } catch (final TrellisRuntimeException ex) {
            LOGGER.debug("Invalid RDF in the request body: {}", ex.getMessage());
            throw new BadRequestException("The request body is not valid " + syntax.getName(), ex);
        }
    }

    private void checkConstraints(final Node identifier, final String url, final Node model, final Graph graph,
            final Lang syntax) {
        final List<ConstraintViolation> violations = new ArrayList<>();
        context.services().getConstraintServices().forEach(service ->
                service.constrainedBy(identifier, model, graph).forEach(violations::add));
        if (!violations.isEmpty()) {
            throw constraintViolation(violations, context.services().getIOService(), syntax, url);
        }
    }

    private Lang getRdfSyntax(final String contentType) {
        if (contentType == null) {
            return null;
        }
        final MediaType mediaType;
        try {
            mediaType = MediaType.valueOf(contentType);
        } catch (final IllegalArgumentException ex) {
            throw new BadRequestException("Invalid Content-Type header", ex);
        }
        final String name = mediaType.getType() + "/" + mediaType.getSubtype();
        return context.services().getIOService().supportedReadSyntaxes().stream()
            .filter(lang -> lang.getHeaderString().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    /**
     * Get the type of the new resource from the Link headers, or from the media type if there are none.
     */
    private Node getInteractionModel(final Lang syntax) {
        final Set<String> types = getRequestedTypes();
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

    private Set<String> getRequestedTypes() {
        final List<String> headers = context.request().getHeaders().getOrDefault(LINK, List.of());
        try {
            return headers.stream().flatMap(LINK_SEPARATOR::splitAsStream).map(Link::valueOf)
                .filter(link -> link.getRels().contains(Link.TYPE)).map(link -> link.getUri().toString())
                .filter(uri -> uri.startsWith(LDP.getNamespace())).collect(toSet());
        } catch (final IllegalArgumentException ex) {
            throw new BadRequestException("Invalid Link header", ex);
        }
    }

    private static void purge(final BinaryService service, final BinaryMetadata binary, final RuntimeException cause) {
        try {
            service.purgeContent(binary.getIdentifier());
        } catch (final RuntimeException ex) {
            LOGGER.warn("Unable to remove the content at {}: {}", binary.getIdentifier(), ex.getMessage());
            cause.addSuppressed(ex);
        }
    }
}

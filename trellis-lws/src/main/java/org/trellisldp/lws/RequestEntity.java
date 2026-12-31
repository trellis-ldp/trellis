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

import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.http.impl.HttpUtils.constraintViolation;
import static org.trellisldp.http.impl.HttpUtils.isLdpType;
import static org.trellisldp.http.impl.HttpUtils.skolemizeTriples;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.core.MediaType;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.slf4j.Logger;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.ConstraintViolation;
import org.trellisldp.api.Linkset;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.impl.BinaryContent;
import org.trellisldp.vocabulary.LDP;

/**
 * The body of a request that creates or changes a resource.
 */
final class RequestEntity {

    private static final Logger LOGGER = getLogger(RequestEntity.class);
    private static final int UNPROCESSABLE_CONTENT = 422;

    private final RequestContext context;
    private final InputStream entity;

    /**
     * Create an entity for one request.
     *
     * @param context the request
     * @param entity the request body
     */
    RequestEntity(final RequestContext context, final InputStream entity) {
        this.context = context;
        this.entity = entity;
    }

    /**
     * Check that there is no request body.
     *
     * @param message the message of the error if there is one
     * @throws BadRequestException if the request body is not empty
     */
    void checkEmpty(final String message) {
        try {
            if (entity.read() != -1) {
                throw new BadRequestException(message);
            }
        } catch (final IOException ex) {
            throw unreadable(ex);
        }
    }

    /**
     * Get the Content-Type header.
     *
     * @return the header exactly as the client sent it, or null if there is none
     * @throws BadRequestException if the header is not valid
     */
    String getContentType() {
        final String contentType = context.request().getContentType();
        if (contentType != null) {
            parse(contentType);
        }
        return contentType;
    }

    /**
     * Find the syntax of the request body.
     *
     * @param supported the supported syntaxes
     * @return the syntax, or null if there is no Content-Type header or if the syntax is not supported
     * @throws BadRequestException if the Content-Type header is not valid
     */
    Lang getSyntax(final Collection<Lang> supported) {
        final String name = getMediaType();
        return supported.stream().filter(lang -> lang.getHeaderString().equalsIgnoreCase(name)).findFirst()
            .orElse(null);
    }

    /**
     * Read the request body as a linkset.
     *
     * @param url the URL of the linkset
     * @return the linkset, with absolute URLs
     * @throws NotSupportedException if the request body has another media type
     * @throws BadRequestException if the request body is not valid
     */
    Linkset readLinkset(final String url) {
        return new LinksetReader(url).read(readText(ResourceLinks.MEDIA_TYPE));
    }

    /**
     * Apply the request body to a linkset, as a patch.
     *
     * @param linkset the current linkset, as JSON
     * @param url the URL of the linkset
     * @param maxLength the maximum length of the JSON document
     * @return the changed linkset, with absolute URLs
     * @throws NotSupportedException if the request body has another media type
     * @throws BadRequestException if the request body is not valid
     * @throws ClientErrorException if the patch does not apply to the linkset, or if the result is not valid
     */
    Linkset patchLinkset(final String linkset, final String url, final long maxLength) {
        final String changed = LinksetPatch.read(readText(LinksetPatch.MEDIA_TYPE)).apply(linkset, maxLength);
        try {
            return new LinksetReader(url).read(changed);
        } catch (final BadRequestException ex) {
            // The patch itself is valid (RFC 5789, Section 2.2)
            throw new ClientErrorException("The patch does not result in a valid linkset", UNPROCESSABLE_CONTENT, ex);
        }
    }

    /**
     * Read the request body as RDF.
     *
     * @param url the base URL
     * @param syntax the RDF syntax
     * @return the triples to store
     * @throws BadRequestException if the request body is not valid
     */
    List<Triple> readTriples(final String url, final Lang syntax) {
        try (final InputStream in = new ByteArrayInputStream(entity.readAllBytes());
                final Stream<Triple> triples = context.services().getIOService().read(in, syntax, url)) {
            return toStoredTriples(triples);
        } catch (final IOException ex) {
            throw unreadable(ex);
        } catch (final TrellisRuntimeException ex) {
            LOGGER.debug("Invalid RDF in the request body: {}", ex.getMessage());
            throw new BadRequestException("The request body is not valid " + syntax.getName(), ex);
        }
    }

    /**
     * Apply the request body to a graph, as an update command.
     *
     * @param graph the graph, with external URLs
     * @param url the base URL
     * @param syntax the syntax of the command
     * @return the triples to store
     * @throws BadRequestException if the request body is not valid
     */
    List<Triple> update(final Graph graph, final String url, final Lang syntax) {
        try {
            final String command = new String(entity.readAllBytes(), UTF_8);
            context.services().getIOService().update(graph, command, syntax, url);
        } catch (final IOException ex) {
            throw unreadable(ex);
        } catch (final TrellisRuntimeException ex) {
            LOGGER.debug("Invalid update in the request body: {}", ex.getMessage());
            throw new BadRequestException("The request body is not a valid update", ex);
        }
        try (final Stream<Triple> triples = graph.stream()) {
            return toStoredTriples(triples);
        }
    }

    /**
     * Store the request body as the content of a binary resource, and then store the resource itself. If the resource
     * cannot be stored, this removes the content again.
     *
     * @param identifier the identifier of the resource
     * @param mimeType the media type of the content, or null if it is not known
     * @param action the action that stores the resource
     */
    void storeBinary(final Node identifier, final String mimeType, final Consumer<BinaryMetadata> action) {
        final BinaryService service = context.services().getBinaryService();
        final BinaryMetadata binary = BinaryMetadata.builder(createIRI(service.generateIdentifier(identifier)))
            .mimeType(mimeType != null ? mimeType : APPLICATION_OCTET_STREAM)
            .hints(context.request().getHeaders()).build();
        BinaryContent.store(service, binary, entity, action);
    }

    /**
     * Check that a graph can be stored.
     *
     * @param identifier the identifier of the resource
     * @param url the URL of the resource
     * @param model the interaction model of the resource
     * @param graph the graph
     * @param syntax the syntax of an error response
     */
    void checkConstraints(final Node identifier, final String url, final Node model, final Graph graph,
            final Lang syntax) {
        final List<ConstraintViolation> violations = new ArrayList<>();
        context.services().getConstraintServices().forEach(service ->
                service.constrainedBy(identifier, model, graph).forEach(violations::add));
        if (!violations.isEmpty()) {
            throw constraintViolation(violations, context.services().getIOService(), syntax, url);
        }
    }

    private String readText(final MediaType mediaType) {
        if (!mediaType.toString().equalsIgnoreCase(getMediaType())) {
            throw new NotSupportedException("The media type of the request body must be " + mediaType);
        }
        try {
            return new String(entity.readAllBytes(), UTF_8);
        } catch (final IOException ex) {
            throw unreadable(ex);
        }
    }

    /**
     * Get the media type of the request body without its parameters, or null if there is no Content-Type header.
     */
    private String getMediaType() {
        final String contentType = context.request().getContentType();
        if (contentType == null) {
            return null;
        }
        final MediaType mediaType = parse(contentType);
        return mediaType.getType() + "/" + mediaType.getSubtype();
    }

    private List<Triple> toStoredTriples(final Stream<Triple> triples) {
        // The server manages the triples that this removes
        return triples.filter(triple -> !isLdpType(triple) && !LDP.contains.equals(triple.getPredicate()))
            .map(skolemizeTriples(context.services().getResourceService(), context.baseUrl())).toList();
    }

    private static MediaType parse(final String contentType) {
        try {
            return MediaType.valueOf(contentType);
        } catch (final IllegalArgumentException ex) {
            throw new BadRequestException("Invalid Content-Type header", ex);
        }
    }

    private static BadRequestException unreadable(final IOException ex) {
        // The message of an error may describe the implementation, so it is logged rather than returned
        LOGGER.debug("Error reading the request body: {}", ex.getMessage());
        return new BadRequestException("Unable to read the request body", ex);
    }
}

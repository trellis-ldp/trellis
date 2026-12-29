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

import static jakarta.ws.rs.HttpMethod.GET;
import static jakarta.ws.rs.HttpMethod.HEAD;
import static jakarta.ws.rs.HttpMethod.OPTIONS;
import static jakarta.ws.rs.core.HttpHeaders.ACCEPT;
import static jakarta.ws.rs.core.HttpHeaders.ALLOW;
import static jakarta.ws.rs.core.HttpHeaders.VARY;
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static jakarta.ws.rs.core.Response.Status.GONE;
import static jakarta.ws.rs.core.Response.noContent;
import static jakarta.ws.rs.core.Response.ok;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.http.HttpConstants.ACCEPT_RANGES;
import static org.trellisldp.http.HttpConstants.ORIGIN;
import static org.trellisldp.http.HttpConstants.PREFER;
import static org.trellisldp.http.HttpConstants.PREFERENCE_APPLIED;
import static org.trellisldp.http.Prefer.PREFER_REPRESENTATION;
import static org.trellisldp.http.Prefer.PREFER_RETURN;
import static org.trellisldp.http.impl.HttpUtils.checkConditions;
import static org.trellisldp.http.impl.HttpUtils.getDefaultProfile;
import static org.trellisldp.http.impl.HttpUtils.getProfile;
import static org.trellisldp.http.impl.HttpUtils.getSyntax;
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;
import static org.trellisldp.http.impl.HttpUtils.sha256Hex;
import static org.trellisldp.http.impl.HttpUtils.triplePreferences;
import static org.trellisldp.http.impl.HttpUtils.unskolemizeTriples;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotAcceptableException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import jakarta.ws.rs.core.StreamingOutput;

import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.Quad;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Resource;
import org.trellisldp.http.Prefer;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.TrellisRequest;
import org.trellisldp.http.impl.BinaryContent;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Builds the responses to GET, HEAD and OPTIONS requests.
 */
final class GetHandler {

    private static final String DESCRIBED_BY = "describedby";
    private static final String DESCRIBES = "describes";
    private static final String ROOT_IDENTIFIER = TRELLIS_DATA_PREFIX + LwsAddressing.ROOT;

    // A client can name any graph in a Prefer header, so only these graphs are ever returned
    private static final Set<Node> RESOURCE_GRAPHS = Set.of(Trellis.PreferUserManaged, Trellis.PreferServerManaged,
            LDP.PreferContainment);

    private final TrellisRequest request;
    private final ServiceBundler services;
    private final LwsAddressing addressing;
    private final LwsPath path;
    private final String baseUrl;
    private final String jsonLdProfile;

    /**
     * Create a handler for one request.
     *
     * @param request the request
     * @param services the Trellis services
     * @param addressing the URLs of the server
     * @param path the requested path
     * @param baseUrl the base URL of the server, with a trailing slash
     * @param jsonLdProfile the default JSON-LD profile, may be null
     */
    GetHandler(final TrellisRequest request, final ServiceBundler services, final LwsAddressing addressing,
            final LwsPath path, final String baseUrl, final String jsonLdProfile) {
        this.request = request;
        this.services = services;
        this.addressing = addressing;
        this.path = path;
        this.baseUrl = baseUrl;
        this.jsonLdProfile = jsonLdProfile;
    }

    /**
     * Build the response to a GET or HEAD request.
     *
     * @return the response
     */
    Response get() {
        final Resource resource = findResource();
        final EntityTag etag = new EntityTag(sha256Hex(resource.getRevision()));
        final ResponseBuilder builder = ok().tag(etag).header(ALLOW, allowedMethods());
        if (resource.getModified() != null) {
            builder.lastModified(Date.from(resource.getModified()));
        }
        addLinks(builder, resource);

        if (path.type() == LwsPath.Type.RESOURCE && isBinary(resource)) {
            return getBinary(builder, resource, etag);
        }
        return getRdf(builder, resource, etag);
    }

    /**
     * Build the response to an OPTIONS request.
     *
     * @return the response
     */
    Response options() {
        findResource();
        return noContent().header(ALLOW, allowedMethods()).build();
    }

    private Resource findResource() {
        final Resource resource = services.getResourceService().get(
                services.getResourceService().getResourceIdentifier(baseUrl, path.resource()));
        if (Resource.SpecialResources.MISSING_RESOURCE.equals(resource)) {
            throw new NotFoundException();
        } else if (Resource.SpecialResources.DELETED_RESOURCE.equals(resource)) {
            throw new ClientErrorException(GONE);
        }

        final boolean found = switch (path.type()) {
            case RESOURCE -> true;
            // An RDF source is its own description
            case DESCRIPTION -> !LDP.RDFSource.equals(resource.getInteractionModel());
            case EXTENSION -> hasTriples(resource, getExtensionGraph());
            case LINKSET, TIMEMAP, VERSION, PAGE -> false;
        };
        if (!found) {
            throw new NotFoundException();
        }
        return resource;
    }

    private Response getBinary(final ResponseBuilder builder, final Resource resource, final EntityTag etag) {
        final BinaryMetadata metadata = resource.getBinaryMetadata()
            .orElseThrow(() -> new InternalServerErrorException("Missing binary metadata"));
        final String mimeType = metadata.getMimeType().orElse(APPLICATION_OCTET_STREAM);

        // The RDF about a binary is in its description, so there is no other representation to negotiate here
        if (getSyntax(services.getIOService(), request.getAcceptableMediaTypes(), mimeType) != null) {
            throw new NotAcceptableException();
        }
        checkConditions(request, etag, resource.getModified());

        builder.type(mimeType).header(ACCEPT_RANGES, "bytes").header(VARY, String.join(",", ACCEPT, ORIGIN));
        // The Range header applies only to GET (RFC 9110, Section 14.2)
        if (HEAD.equals(request.getMethod())) {
            return builder.build();
        }
        return BinaryContent.addEntity(builder, request, services.getBinaryService().get(metadata.getIdentifier()),
                etag, resource.getModified()).build();
    }

    private Response getRdf(final ResponseBuilder builder, final Resource resource, final EntityTag etag) {
        final Lang syntax = getSyntax(services.getIOService(), request.getAcceptableMediaTypes(), null);
        checkConditions(request, etag, resource.getModified());

        builder.type(syntax.getHeaderString());
        final Set<Node> graphs = switch (path.type()) {
            case RESOURCE -> getPreferredGraphs(builder);
            case EXTENSION -> Set.of(getExtensionGraph());
            default -> Set.of(Trellis.PreferUserManaged);
        };
        builder.header(VARY, path.type() == LwsPath.Type.RESOURCE ? String.join(",", ACCEPT, ORIGIN, PREFER)
                : String.join(",", ACCEPT, ORIGIN));
        if (HEAD.equals(request.getMethod())) {
            return builder.build();
        }

        // Read the triples now, so that a storage error is reported with a proper error response
        final List<Triple> triples;
        try (final Stream<Quad> quads = resource.stream(graphs)) {
            triples = quads.map(GetHandler::toLwsIdentifiers)
                .map(unskolemizeTriples(services.getResourceService(), baseUrl)).toList();
        }
        final Node requestedProfile = getProfile(request.getAcceptableMediaTypes(), syntax);
        final Node profile = requestedProfile != null ? requestedProfile : getDefaultProfile(jsonLdProfile);
        final String url = getRepresentationUrl();
        return builder.entity((StreamingOutput) out ->
                services.getIOService().write(triples.stream(), out, syntax, url, profile)).build();
    }

    private Set<Node> getPreferredGraphs(final ResponseBuilder builder) {
        final Prefer prefer = request.getPrefer();
        if (prefer == null || prefer.getPreference().filter(PREFER_REPRESENTATION::equals).isEmpty()) {
            return RESOURCE_GRAPHS;
        }
        builder.header(PREFERENCE_APPLIED, PREFER_RETURN + "=" + PREFER_REPRESENTATION);
        final Set<Node> graphs = triplePreferences(prefer);
        graphs.retainAll(RESOURCE_GRAPHS);
        return graphs;
    }

    private void addLinks(final ResponseBuilder builder, final Resource resource) {
        final boolean primary = path.type() == LwsPath.Type.RESOURCE;
        ldpResourceTypes(primary ? resource.getInteractionModel() : LDP.RDFSource)
            .forEach(type -> builder.link(type.getURI(), Link.TYPE));
        if (primary) {
            final boolean describesItself = LDP.RDFSource.equals(resource.getInteractionModel());
            builder.link(describesItself ? getResourceUrl() : addressing.getDescriptionUrl(getResourceUrl()),
                    DESCRIBED_BY);
        } else if (path.type() == LwsPath.Type.DESCRIPTION) {
            builder.link(getResourceUrl(), DESCRIBES);
        }
    }

    private Node getExtensionGraph() {
        return path.value().flatMap(addressing::getExtensionGraph).orElseThrow(NotFoundException::new);
    }

    private String getResourceUrl() {
        return baseUrl + path.resource();
    }

    private String getRepresentationUrl() {
        return switch (path.type()) {
            case DESCRIPTION -> addressing.getDescriptionUrl(getResourceUrl());
            case EXTENSION -> addressing.getExtensionUrl(getResourceUrl(), path.value().orElseThrow());
            default -> getResourceUrl();
        };
    }

    private static String allowedMethods() {
        return String.join(",", GET, HEAD, OPTIONS);
    }

    private static boolean isBinary(final Resource resource) {
        return LDP.NonRDFSource.equals(resource.getInteractionModel());
    }

    private static boolean hasTriples(final Resource resource, final Node graph) {
        try (final Stream<Quad> quads = resource.stream(graph)) {
            return quads.findAny().isPresent();
        }
    }

    /**
     * Correct the identifiers in the triples that the storage layer generates.
     *
     * <p>The storage layer adds a slash to the identifier of every container, as LDP does. In LWS, only the root
     * container ends with a slash. The triples of a client are not changed.
     */
    private static Triple toLwsIdentifiers(final Quad quad) {
        if (Trellis.PreferServerManaged.equals(quad.getGraph()) || LDP.PreferContainment.equals(quad.getGraph())) {
            return Triple.create(toLwsIdentifier(quad.getSubject()), quad.getPredicate(),
                    toLwsIdentifier(quad.getObject()));
        }
        return quad.asTriple();
    }

    private static Node toLwsIdentifier(final Node node) {
        if (!node.isURI()) {
            return node;
        }
        final String uri = node.getURI();
        if (ROOT_IDENTIFIER.equals(uri + "/")) {
            return createIRI(ROOT_IDENTIFIER);
        }
        if (uri.startsWith(ROOT_IDENTIFIER) && uri.endsWith("/") && !ROOT_IDENTIFIER.equals(uri)) {
            return createIRI(uri.substring(0, uri.length() - 1));
        }
        return node;
    }
}

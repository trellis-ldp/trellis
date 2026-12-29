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

import static jakarta.ws.rs.HttpMethod.HEAD;
import static jakarta.ws.rs.core.HttpHeaders.ACCEPT;
import static jakarta.ws.rs.core.HttpHeaders.VARY;
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static jakarta.ws.rs.core.Response.noContent;
import static jakarta.ws.rs.core.Response.ok;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.ACCEPT_RANGES;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_JSONLD_PROFILE;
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
import static org.trellisldp.http.impl.HttpUtils.triplePreferences;
import static org.trellisldp.http.impl.HttpUtils.unskolemizeTriples;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotAcceptableException;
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
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.IOService;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.http.Prefer;
import org.trellisldp.http.TrellisRequest;
import org.trellisldp.http.impl.BinaryContent;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Builds the responses to GET, HEAD and OPTIONS requests.
 */
@ApplicationScoped
class GetHandler {

    private static final String DESCRIBED_BY = "describedby";
    private static final String DESCRIBES = "describes";

    // A client can name any graph in a Prefer header, so only these graphs are ever returned
    private static final Set<Node> RESOURCE_GRAPHS = Set.of(Trellis.PreferUserManaged, Trellis.PreferServerManaged,
            LDP.PreferContainment);

    @Inject
    ResourceService resourceService;

    @Inject
    IOService ioService;

    @Inject
    BinaryService binaryService;

    private final String jsonLdProfile;

    /**
     * Create the handler from the configuration.
     */
    GetHandler() {
        this.jsonLdProfile = getConfig().getOptionalValue(CONFIG_HTTP_JSONLD_PROFILE, String.class).orElse(null);
    }

    /**
     * Build the response to a GET or HEAD request.
     *
     * @param context the request
     * @return the response
     */
    Response get(final RequestContext context) {
        final Resource resource = context.findResource();
        final EntityTag etag = RequestContext.getEntityTag(resource);
        final ResponseBuilder builder = ok().tag(etag);
        context.addMethods(builder, resource);
        if (resource.getModified() != null) {
            builder.lastModified(Date.from(resource.getModified()));
        }
        addLinks(context, builder, resource);

        if (context.path().type() == LwsPath.Type.RESOURCE && isBinary(resource)) {
            return getBinary(context, builder, resource, etag);
        }
        return getRdf(context, builder, resource, etag);
    }

    /**
     * Build the response to an OPTIONS request.
     *
     * @param context the request
     * @return the response
     */
    Response options(final RequestContext context) {
        final ResponseBuilder builder = noContent();
        context.addMethods(builder, context.findResource());
        return builder.build();
    }

    private Response getBinary(final RequestContext context, final ResponseBuilder builder, final Resource resource,
            final EntityTag etag) {
        final TrellisRequest request = context.request();
        final BinaryMetadata metadata = resource.getBinaryMetadata()
            .orElseThrow(() -> new InternalServerErrorException("Missing binary metadata"));
        final String mimeType = metadata.getMimeType().orElse(APPLICATION_OCTET_STREAM);

        // The RDF about a binary is in its description, so there is no other representation to negotiate here
        if (getSyntax(ioService, request.getAcceptableMediaTypes(), mimeType) != null) {
            throw new NotAcceptableException();
        }
        checkConditions(request, etag, resource.getModified());

        builder.type(mimeType).header(ACCEPT_RANGES, "bytes").header(VARY, String.join(",", ACCEPT, ORIGIN));
        // The Range header applies only to GET (RFC 9110, Section 14.2)
        if (HEAD.equals(request.getMethod())) {
            return builder.build();
        }
        return BinaryContent.addEntity(builder, request, binaryService.get(metadata.getIdentifier()),
                etag, resource.getModified()).build();
    }

    private Response getRdf(final RequestContext context, final ResponseBuilder builder, final Resource resource,
            final EntityTag etag) {
        final TrellisRequest request = context.request();
        final LwsPath path = context.path();
        final Lang syntax = getSyntax(ioService, request.getAcceptableMediaTypes(), null);
        checkConditions(request, etag, resource.getModified());

        builder.type(syntax.getHeaderString());
        final Set<Node> graphs = switch (path.type()) {
            case RESOURCE -> getPreferredGraphs(request, builder);
            case EXTENSION -> Set.of(context.getExtensionGraph());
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
                .map(unskolemizeTriples(resourceService, context.baseUrl())).toList();
        }
        final Node requestedProfile = getProfile(request.getAcceptableMediaTypes(), syntax);
        final Node profile = requestedProfile != null ? requestedProfile : getDefaultProfile(jsonLdProfile);
        final String url = getRepresentationUrl(context);
        return builder.entity((StreamingOutput) out ->
                ioService.write(triples.stream(), out, syntax, url, profile)).build();
    }

    private static Set<Node> getPreferredGraphs(final TrellisRequest request, final ResponseBuilder builder) {
        final Prefer prefer = request.getPrefer();
        if (prefer == null || prefer.getPreference().filter(PREFER_REPRESENTATION::equals).isEmpty()) {
            return RESOURCE_GRAPHS;
        }
        builder.header(PREFERENCE_APPLIED, PREFER_RETURN + "=" + PREFER_REPRESENTATION);
        final Set<Node> graphs = triplePreferences(prefer);
        graphs.retainAll(RESOURCE_GRAPHS);
        return graphs;
    }

    private static void addLinks(final RequestContext context, final ResponseBuilder builder,
            final Resource resource) {
        final LwsPath path = context.path();
        final boolean primary = path.type() == LwsPath.Type.RESOURCE;
        ldpResourceTypes(primary ? resource.getInteractionModel() : LDP.RDFSource)
            .forEach(type -> builder.link(type.getURI(), Link.TYPE));
        if (primary) {
            final boolean describesItself = LDP.RDFSource.equals(resource.getInteractionModel());
            final String url = context.getResourceUrl();
            builder.link(describesItself ? url : context.addressing().getDescriptionUrl(url), DESCRIBED_BY);
        } else if (path.type() == LwsPath.Type.DESCRIPTION) {
            builder.link(context.getResourceUrl(), DESCRIBES);
        }
    }

    private static String getRepresentationUrl(final RequestContext context) {
        final LwsPath path = context.path();
        final String url = context.getResourceUrl();
        return switch (path.type()) {
            case DESCRIPTION -> context.addressing().getDescriptionUrl(url);
            case EXTENSION -> context.addressing().getExtensionUrl(url, path.value().orElseThrow());
            default -> url;
        };
    }

    private static boolean isBinary(final Resource resource) {
        return LDP.NonRDFSource.equals(resource.getInteractionModel());
    }

    /**
     * Correct the identifiers in the triples that the storage layer generates.
     *
     * <p>The storage layer adds a slash to the identifier of every container, as LDP does. In LWS, only the root
     * container ends with a slash. The triples of a client are not changed.
     */
    private static Triple toLwsIdentifiers(final Quad quad) {
        if (Trellis.PreferServerManaged.equals(quad.getGraph()) || LDP.PreferContainment.equals(quad.getGraph())) {
            return Triple.create(RequestContext.toLwsIdentifier(quad.getSubject()), quad.getPredicate(),
                    RequestContext.toLwsIdentifier(quad.getObject()));
        }
        return quad.asTriple();
    }
}

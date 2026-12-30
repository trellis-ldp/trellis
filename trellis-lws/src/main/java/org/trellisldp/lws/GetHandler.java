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
import static jakarta.ws.rs.HttpMethod.OPTIONS;
import static jakarta.ws.rs.core.HttpHeaders.ACCEPT;
import static jakarta.ws.rs.core.HttpHeaders.VARY;
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static jakarta.ws.rs.core.Response.Status.PERMANENT_REDIRECT;
import static jakarta.ws.rs.core.Response.noContent;
import static jakarta.ws.rs.core.Response.ok;
import static jakarta.ws.rs.core.Response.status;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.ACCEPT_DATETIME;
import static org.trellisldp.http.HttpConstants.ACCEPT_RANGES;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_JSONLD_PROFILE;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_MEMENTO_HEADER_DATES;
import static org.trellisldp.http.HttpConstants.MEMENTO;
import static org.trellisldp.http.HttpConstants.MEMENTO_DATETIME;
import static org.trellisldp.http.HttpConstants.ORIGIN;
import static org.trellisldp.http.HttpConstants.ORIGINAL;
import static org.trellisldp.http.HttpConstants.PREFER;
import static org.trellisldp.http.HttpConstants.PREFERENCE_APPLIED;
import static org.trellisldp.http.HttpConstants.TIMEGATE;
import static org.trellisldp.http.Prefer.PREFER_REPRESENTATION;
import static org.trellisldp.http.Prefer.PREFER_RETURN;
import static org.trellisldp.http.impl.HttpUtils.checkConditions;
import static org.trellisldp.http.impl.HttpUtils.getDefaultProfile;
import static org.trellisldp.http.impl.HttpUtils.getProfile;
import static org.trellisldp.http.impl.HttpUtils.getSyntax;
import static org.trellisldp.http.impl.HttpUtils.isContainer;
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;
import static org.trellisldp.http.impl.HttpUtils.triplePreferences;
import static org.trellisldp.http.impl.HttpUtils.unskolemizeTriples;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotAcceptableException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import jakarta.ws.rs.core.StreamingOutput;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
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
import org.trellisldp.http.AcceptDatetime;
import org.trellisldp.http.Prefer;
import org.trellisldp.http.TrellisRequest;
import org.trellisldp.http.impl.BinaryContent;
import org.trellisldp.http.impl.MementoResource;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Builds the responses to GET, HEAD and OPTIONS requests.
 */
@ApplicationScoped
class GetHandler {

    private static final String DESCRIBED_BY = "describedby";
    private static final String DESCRIBES = "describes";
    private static final String FIRST = "first";
    private static final String NEXT = "next";
    private static final String STORAGE = "https://www.w3.org/ns/lws#storage";
    private static final String UP = "up";

    // A client can name any graph in a Prefer header, so only these graphs are ever returned
    private static final Set<Node> RESOURCE_GRAPHS = Set.of(Trellis.PreferUserManaged, Trellis.PreferServerManaged,
            LDP.PreferContainment);

    // The RDF from the client about a container is only in its description
    private static final Set<Node> LISTING_GRAPHS = Set.of(Trellis.PreferServerManaged, LDP.PreferContainment);

    @Inject
    ResourceService resourceService;

    @Inject
    IOService ioService;

    @Inject
    BinaryService binaryService;

    @Inject
    ContainerPages pages;

    private final String jsonLdProfile;
    private final boolean includeMementoDates;

    /**
     * Create the handler from the configuration.
     */
    GetHandler() {
        this.jsonLdProfile = getConfig().getOptionalValue(CONFIG_HTTP_JSONLD_PROFILE, String.class).orElse(null);
        this.includeMementoDates = getConfig().getOptionalValue(CONFIG_HTTP_MEMENTO_HEADER_DATES, Boolean.class)
            .orElse(Boolean.TRUE);
    }

    /**
     * Build the response to a GET or HEAD request.
     *
     * @param context the request
     * @return the response
     */
    Response get(final RequestContext context) {
        final Resource resource = context.findResource();
        if (context.path().type() == LwsPath.Type.STORAGE) {
            return getStorageDescription(context, resource);
        } else if (context.path().type() == LwsPath.Type.STORAGE_REDIRECT) {
            return status(PERMANENT_REDIRECT).location(URI.create(context.getStorageUrl())).build();
        } else if (context.path().type() == LwsPath.Type.TIMEMAP) {
            return getTimeMap(context);
        } else if (hasVersions(context) && context.request().getHeaders().containsKey(ACCEPT_DATETIME)) {
            return getTimeGate(context);
        }

        final EntityTag etag = context.path().type() == LwsPath.Type.PAGE ? context.getPageEntityTag(resource)
            : RequestContext.getEntityTag(resource);
        final ResponseBuilder builder = ok().tag(etag);
        context.addMethods(builder, resource);
        if (resource.getModified() != null) {
            builder.lastModified(Date.from(resource.getModified()));
        }
        addLinks(context, builder, resource);

        if (isPrimary(context.path()) && isBinary(resource)) {
            addVersionLinks(context, builder, resource, false);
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
        final Resource resource = context.findResource();
        context.checkMethod(resource, OPTIONS);
        final ResponseBuilder builder = noContent();
        context.addMethods(builder, resource);
        return builder.build();
    }

    private static Response getStorageDescription(final RequestContext context, final Resource root) {
        final TrellisRequest request = context.request();
        final MediaType type = request.getAcceptableMediaTypes().stream()
            .flatMap(accepted -> StorageDescription.MEDIA_TYPES.stream().filter(accepted::isCompatible))
            .findFirst().orElseThrow(NotAcceptableException::new);
        final ResponseBuilder builder = ok().type(type).link(context.getStorageUrl(), STORAGE)
            .header(VARY, getVary(context));
        context.addMethods(builder, root);
        if (HEAD.equals(request.getMethod())) {
            return builder.build();
        }
        return builder.entity(Json.write(StorageDescription.from(context.getStorageUrl(), context.getResourceUrl())))
            .build();
    }

    private Response getTimeMap(final RequestContext context) {
        return getMementoResource(context).getTimeMapBuilder(context.getVersions(), context.getResourceUrl(),
                context.request().getAcceptableMediaTypes(), context.baseUrl())
            .link(context.getStorageUrl(), STORAGE).header(VARY, String.join(",", ACCEPT, ORIGIN)).build();
    }

    /**
     * Redirect to the version that was current at the requested time, or to the first one if the time is before that
     * (RFC 7089, Section 4.5.3).
     */
    private Response getTimeGate(final RequestContext context) {
        final AcceptDatetime datetime = context.request().getDatetime();
        if (datetime == null) {
            throw new BadRequestException("Invalid Accept-Datetime header");
        }
        final SortedSet<Instant> versions = context.getVersions();
        if (versions.isEmpty()) {
            throw new NotAcceptableException();
        }
        final SortedSet<Instant> earlier = versions.headSet(datetime.instant().plusSeconds(1));
        final Instant version = earlier.isEmpty() ? versions.first() : earlier.last();
        return getMementoResource(context)
            .getTimeGateBuilder(versions, context.getResourceUrl(), new AcceptDatetime(version))
            .link(context.getStorageUrl(), STORAGE).header(VARY, getVary(context)).build();
    }

    private MementoResource getMementoResource(final RequestContext context) {
        return new MementoResource(context.services(), context.addressing(), includeMementoDates);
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

        builder.type(mimeType).header(ACCEPT_RANGES, "bytes").header(VARY, getVary(context));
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
        if (isListing(path, resource)) {
            final Optional<MediaType> type = ContainerListing.getMediaType(ioService,
                    request.getAcceptableMediaTypes());
            if (type.isPresent()) {
                return getListing(context, builder.type(type.get()), resource, etag);
            }
        }
        final Lang syntax = getSyntax(ioService, request.getAcceptableMediaTypes(), null);
        checkConditions(request, etag, resource.getModified());

        builder.type(syntax.getHeaderString());
        final Set<Node> graphs = switch (path.type()) {
            case RESOURCE, VERSION, PAGE -> getPreferredGraphs(request, builder, isListing(path, resource)
                    ? LISTING_GRAPHS : RESOURCE_GRAPHS);
            case EXTENSION -> Set.of(context.getExtensionGraph());
            default -> Set.of(Trellis.PreferUserManaged);
        };
        builder.header(VARY, isPrimary(path) ? getVary(context, PREFER) : getVary(context));
        final Optional<ContainerPages.Page> page = getPage(context, resource, graphs);
        final boolean paged = page.isPresent() && isPaged(context, page.get());
        if (paged) {
            addPageLinks(context, builder, page.get());
        }
        if (isPrimary(path)) {
            addVersionLinks(context, builder, resource, paged);
        }
        if (HEAD.equals(request.getMethod())) {
            return builder.build();
        }

        // Read the triples now, so that a storage error is reported with a proper error response
        final List<Triple> triples = new ArrayList<>();
        try (final Stream<Quad> quads = resource.stream(page.isPresent() ? withoutContainment(graphs) : graphs)) {
            quads.map(quad -> toLwsIdentifiers(context.addressing(), quad))
                .map(unskolemizeTriples(resourceService, context.baseUrl())).forEach(triples::add);
        }
        page.ifPresent(p -> addMembers(context, triples, p));
        final Node requestedProfile = getProfile(request.getAcceptableMediaTypes(), syntax);
        final Node profile = requestedProfile != null ? requestedProfile : getDefaultProfile(jsonLdProfile);
        final String url = getRepresentationUrl(context);
        return builder.entity((StreamingOutput) out ->
                ioService.write(triples.stream(), out, syntax, url, profile)).build();
    }

    /**
     * Build a listing in the form that LWS defines. It always has the members, so a Prefer header does not change it.
     */
    private Response getListing(final RequestContext context, final ResponseBuilder builder, final Resource resource,
            final EntityTag etag) {
        final ContainerPages.Page page = pages.read(context.getIdentifier(), context.getPageCursor());
        final byte[] listing = Json.write(ContainerListing.from(context.getResourceUrl(),
                    resourceService.countMembers(context.getIdentifier()), page.members(), context::getUrl));
        // The members can change without the container. An empty container keeps its entity tag, for conditional DELETE
        final EntityTag tag = page.members().isEmpty() ? etag
            : RequestContext.getEntityTag(etag.getValue() + new String(listing, UTF_8));
        final Instant modified = page.getModified(resource.getModified());
        checkConditions(context.request(), tag, modified);

        builder.tag(tag).lastModified(Date.from(modified)).header(VARY, getVary(context, PREFER));
        final boolean paged = isPaged(context, page);
        if (paged) {
            addPageLinks(context, builder, page);
        }
        addVersionLinks(context, builder, resource, paged);
        if (HEAD.equals(context.request().getMethod())) {
            return builder.build();
        }
        return builder.entity(listing).build();
    }

    /**
     * Check whether the response is a listing of the current members of a container. A version is stored with all of
     * its members and its description, so it is not a listing.
     */
    private static boolean isListing(final LwsPath path, final Resource resource) {
        return (path.type() == LwsPath.Type.RESOURCE || path.type() == LwsPath.Type.PAGE)
            && isContainer(resource.getInteractionModel());
    }

    private static boolean isPaged(final RequestContext context, final ContainerPages.Page page) {
        return context.path().type() == LwsPath.Type.PAGE || page.next().isPresent();
    }

    /**
     * Read the requested page of a container listing.
     */
    private Optional<ContainerPages.Page> getPage(final RequestContext context, final Resource resource,
            final Set<Node> graphs) {
        if (isListing(context.path(), resource) && graphs.contains(LDP.PreferContainment)) {
            return Optional.of(pages.read(context.getIdentifier(), context.getPageCursor()));
        }
        return Optional.empty();
    }

    private static void addPageLinks(final RequestContext context, final ResponseBuilder builder,
            final ContainerPages.Page page) {
        final String url = context.getResourceUrl();
        builder.link(url, FIRST);
        page.next().ifPresent(cursor -> builder.link(context.addressing().getPageUrl(url, cursor), NEXT));
    }

    private static void addMembers(final RequestContext context, final List<Triple> triples,
            final ContainerPages.Page page) {
        final Node container = createURI(context.getResourceUrl());
        page.members().forEach(member -> triples.add(
                    Triple.create(container, LDP.contains, createURI(context.getUrl(member.identifier())))));
    }

    /**
     * Leave out the members, because reading them from the resource always reads all of them.
     */
    private static Set<Node> withoutContainment(final Set<Node> graphs) {
        final Set<Node> others = new HashSet<>(graphs);
        others.remove(LDP.PreferContainment);
        return others;
    }

    private static Set<Node> getPreferredGraphs(final TrellisRequest request, final ResponseBuilder builder,
            final Set<Node> available) {
        final Prefer prefer = request.getPrefer();
        if (prefer == null || prefer.getPreference().filter(PREFER_REPRESENTATION::equals).isEmpty()) {
            return available;
        }
        builder.header(PREFERENCE_APPLIED, PREFER_RETURN + "=" + PREFER_REPRESENTATION);
        final Set<Node> graphs = triplePreferences(prefer);
        graphs.retainAll(available);
        return graphs;
    }

    private void addLinks(final RequestContext context, final ResponseBuilder builder,
            final Resource resource) {
        final LwsPath path = context.path();
        builder.link(context.getStorageUrl(), STORAGE);
        // A description or an extension graph is not an LWS resource, so it only has LDP types
        final Stream<String> types = isPrimary(path) ? ResourceTypes.getTypes(resource.getInteractionModel())
            : ldpResourceTypes(LDP.RDFSource).map(Node::getURI);
        types.forEach(type -> builder.link(type, Link.TYPE));
        if (path.type() == LwsPath.Type.RESOURCE) {
            final boolean describesItself = LDP.RDFSource.equals(resource.getInteractionModel());
            final String url = context.getResourceUrl();
            builder.link(describesItself ? url : context.addressing().getDescriptionUrl(url), DESCRIBED_BY);
            // The root container has no parent
            resource.getContainer().ifPresent(parent -> builder.link(context.getUrl(parent), UP));
        } else if (path.type() == LwsPath.Type.DESCRIPTION) {
            builder.link(context.getResourceUrl(), DESCRIBES);
        }
    }

    /**
     * Add the links to the versions of a resource.
     *
     * <p>In a paged response, the first link refers to the first page, so the optional links to the first and last
     * versions are left out. They are also in the TimeMap.
     */
    private void addVersionLinks(final RequestContext context, final ResponseBuilder builder,
            final Resource resource, final boolean paged) {
        final SortedSet<Instant> versions = context.getVersions();
        if (context.path().type() != LwsPath.Type.PAGE && !versions.isEmpty()) {
            final boolean version = context.path().type() == LwsPath.Type.VERSION;
            final MementoResource mementos = getMementoResource(context);
            builder.link(context.getResourceUrl(), ORIGINAL + " " + TIMEGATE);
            MementoResource.getMementoHeaders(context.addressing(), context.getResourceUrl(), versions,
                    version ? resource.getModified() : null)
                .filter(link -> !paged || !link.getRels().contains(MEMENTO))
                .map(mementos::filterLinkParams).forEach(builder::links);
            if (version) {
                builder.header(MEMENTO_DATETIME, Date.from(resource.getModified()));
            }
        }
    }

    private static boolean hasVersions(final RequestContext context) {
        return context.versioning() && context.path().type() == LwsPath.Type.RESOURCE;
    }

    /**
     * Check whether the path refers to a resource, to a version of it or to a page of it, and not to something about
     * the resource.
     */
    private static boolean isPrimary(final LwsPath path) {
        return path.type() == LwsPath.Type.RESOURCE || path.type() == LwsPath.Type.VERSION
            || path.type() == LwsPath.Type.PAGE;
    }

    private static String getVary(final RequestContext context, final String... names) {
        final List<String> headers = new ArrayList<>(List.of(ACCEPT, ORIGIN));
        headers.addAll(List.of(names));
        if (hasVersions(context)) {
            headers.add(ACCEPT_DATETIME);
        }
        return String.join(",", headers);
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
    private static Triple toLwsIdentifiers(final LwsAddressing addressing, final Quad quad) {
        if (Trellis.PreferServerManaged.equals(quad.getGraph()) || LDP.PreferContainment.equals(quad.getGraph())) {
            return Triple.create(addressing.toLwsIdentifier(quad.getSubject()), quad.getPredicate(),
                    addressing.toLwsIdentifier(quad.getObject()));
        }
        return quad.asTriple();
    }
}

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
package org.trellisldp.ldp.impl;

import static jakarta.ws.rs.HttpMethod.DELETE;
import static jakarta.ws.rs.HttpMethod.GET;
import static jakarta.ws.rs.HttpMethod.HEAD;
import static jakarta.ws.rs.HttpMethod.OPTIONS;
import static jakarta.ws.rs.HttpMethod.PATCH;
import static jakarta.ws.rs.HttpMethod.POST;
import static jakarta.ws.rs.HttpMethod.PUT;
import static jakarta.ws.rs.core.HttpHeaders.ACCEPT;
import static jakarta.ws.rs.core.HttpHeaders.ALLOW;
import static jakarta.ws.rs.core.HttpHeaders.VARY;
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static jakarta.ws.rs.core.MediaType.WILDCARD;
import static jakarta.ws.rs.core.Response.Status.GONE;
import static jakarta.ws.rs.core.Response.Status.NO_CONTENT;
import static jakarta.ws.rs.core.Response.Status.PARTIAL_CONTENT;
import static jakarta.ws.rs.core.Response.Status.REQUESTED_RANGE_NOT_SATISFIABLE;
import static jakarta.ws.rs.core.Response.ok;
import static jakarta.ws.rs.core.Response.status;
import static java.lang.String.join;
import static java.util.Date.from;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Stream.concat;
import static java.util.stream.Stream.of;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.normalizePath;
import static org.trellisldp.http.HttpConstants.ACCEPT_DATETIME;
import static org.trellisldp.http.HttpConstants.ACCEPT_PATCH;
import static org.trellisldp.http.HttpConstants.ACCEPT_POST;
import static org.trellisldp.http.HttpConstants.ACCEPT_RANGES;
import static org.trellisldp.http.HttpConstants.CONTENT_RANGE;
import static org.trellisldp.http.HttpConstants.DESCRIPTION;
import static org.trellisldp.http.HttpConstants.IF_RANGE;
import static org.trellisldp.http.HttpConstants.MEMENTO_DATETIME;
import static org.trellisldp.http.HttpConstants.ORIGIN;
import static org.trellisldp.http.HttpConstants.PREFER;
import static org.trellisldp.http.HttpConstants.PREFERENCE_APPLIED;
import static org.trellisldp.http.Prefer.PREFER_MINIMAL;
import static org.trellisldp.http.Prefer.PREFER_REPRESENTATION;
import static org.trellisldp.http.Prefer.PREFER_RETURN;
import static org.trellisldp.http.impl.HttpUtils.checkIfRange;
import static org.trellisldp.http.impl.HttpUtils.getDefaultProfile;
import static org.trellisldp.http.impl.HttpUtils.getProfile;
import static org.trellisldp.http.impl.HttpUtils.getSyntax;
import static org.trellisldp.http.impl.HttpUtils.isContainer;
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;
import static org.trellisldp.http.impl.HttpUtils.triplePreferences;
import static org.trellisldp.http.impl.HttpUtils.unskolemizeTriples;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotAcceptableException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.RedirectionException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.core.UriBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.Quad;
import org.slf4j.Logger;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Resource;
import org.trellisldp.http.Prefer;
import org.trellisldp.http.Range;
import org.trellisldp.http.ResourceAddressing;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.Version;
import org.trellisldp.http.impl.MementoResource;
import org.trellisldp.ldp.LdpAddressing;
import org.trellisldp.ldp.LdpRequest;
import org.trellisldp.vocabulary.LDP;

/**
 * The GET response builder.
 *
 * @author acoburn
 */
public class GetHandler extends BaseLdpHandler {

    private static final Logger LOGGER = getLogger(GetHandler.class);
    private static final ResourceAddressing ADDRESSING = new LdpAddressing();

    private final boolean weakEtags;
    private final boolean includeMementoDates;
    private final boolean isMemento;
    private final String defaultJsonLdProfile;

    private Lang syntax;

    /**
     * A GET response builder.
     *
     * @param req the LDP request
     * @param trellis the Trellis application bundle
     * @param extensions the extension mapping
     * @param config configuration for the get hander
     */
    public GetHandler(final LdpRequest req, final ServiceBundler trellis, final Map<String, Node> extensions,
            final GetConfiguration config) {
        super(req, trellis, extensions, config.baseUrl());
        this.isMemento = config.memento();
        this.weakEtags = config.weakEtags();
        this.includeMementoDates = config.mementoDates();
        this.defaultJsonLdProfile = config.jsonLdProfile();
    }

    /**
     * Initialize the get handler.
     * @param resource the Trellis resource
     * @return the response builder
     */
    public ResponseBuilder initialize(final Resource resource) {

        if (MISSING_RESOURCE.equals(resource)) {
            throw new NotFoundException();
        } else if (DELETED_RESOURCE.equals(resource)) {
            throw new ClientErrorException(GONE);
        }

        // Redirect for certain trailing slash conditions
        handleTrailingSlashRedirection(resource);

        LOGGER.debug("Acceptable media types: {}", getRequest().getAcceptableMediaTypes());

        // Get the requested syntax
        this.syntax = getSyntax(getServices().getIOService(),
            getRequest().getAcceptableMediaTypes(), resource.getBinaryMetadata()
                .filter(b -> !DESCRIPTION.equals(getRequest().getExt()))
                .map(b -> b.getMimeType().orElse(APPLICATION_OCTET_STREAM)).orElse(null));

        // For LDP-NRs, if there is a negotiated RDF syntax, throw a 406 error
        if (LDP.NonRDFSource.equals(resource.getInteractionModel()) && getRequest().getExt() == null &&
                this.syntax != null) {
            throw new NotAcceptableException();
        }

        final Node ext = getExtensionGraphName();
        if (ext != null && resource.stream(ext).findAny().isEmpty()) {
            LOGGER.trace("No stream for extention: {}", ext);
            throw new NotFoundException();
        }

        setResource(resource);
        return ok();
    }

    /**
     * Get the standard headers.
     * @param builder the response builder
     * @return the response builder
     */
    public ResponseBuilder standardHeaders(final ResponseBuilder builder) {

        // Standard HTTP Headers
        final Instant modified = getResource().getModified();
        if (modified != null) {
            builder.lastModified(from(modified));
        }

        if (syntax != null) {
            builder.type(syntax.getHeaderString());
        }

        final Node model;
        if (getRequest().getExt() == null || DESCRIPTION.equals(getRequest().getExt())) {
            model = getResource().getBinaryMetadata().isPresent() && syntax != null
                ? LDP.RDFSource : getResource().getInteractionModel();
        } else {
            model = LDP.RDFSource;
        }

        // Add LDP-required headers
        addLdpHeaders(builder, model);

        // Memento-related headers
        if (isMemento && modified != null) {
            builder.header(MEMENTO_DATETIME, from(modified));
        }

        return builder;
    }

    /**
     * Build the representation for the given resource.
     *
     * @param builder the response builder
     * @return the response builder
     */
    public ResponseBuilder getRepresentation(final ResponseBuilder builder) {
        // Add NonRDFSource-related "describe*" link headers, provided this isn't an extension resource
        getResource().getBinaryMetadata().filter(ds -> getExtensionGraphName() == null).ifPresent(ds -> {
            final String base = getBaseBinaryIdentifier();
            final String description = base + (base.contains("?") ? "&" : "?") + "ext=description";
            if (syntax != null) {
                builder.link(description, "canonical").link(base, "describes")
                    .link(base + "#description", "alternate");
            } else {
                builder.link(base, "canonical").link(description, "describedby")
                    .type(ds.getMimeType().orElse(APPLICATION_OCTET_STREAM));
            }
        });

        // Add a "self" link header
        builder.link(getSelfIdentifier(), "self");

        // NonRDFSources responses
        if (getResource().getBinaryMetadata().isPresent() && syntax == null) {
            return getLdpNr(builder.header(VARY, buildVaryHeader(false)));
        }

        // RDFSource responses
        final Node profile = getProfile(getRequest().getAcceptableMediaTypes(), syntax);
        return getLdpRs(builder.header(VARY, buildVaryHeader(true)), syntax, profile);
    }

    /**
     * Add the memento headers.
     * @param builder the ResponseBuilder
     * @param mementos the list of memento ranges
     * @return the response builder
     */
    public ResponseBuilder addMementoHeaders(final ResponseBuilder builder, final SortedSet<Instant> mementos) {
        // Only show memento links for the user-managed graph (not extension graphs)
        if (getExtensionGraphName() == null) {
            builder.link(getIdentifier(), "original timegate")
                .links(MementoResource.getMementoHeaders(ADDRESSING, getIdentifier(), mementos, isMemento ?
                            getResource().getModified() : null)
                        .map(link -> MementoResource.filterLinkParams(link, !includeMementoDates))
                        .toArray(Link[]::new));
        }
        return builder;
    }

    @Override
    protected String getIdentifier() {
        return LdpAddressing.buildResourceUrl(getRequest(), getBaseUrl());
    }

    private String getSelfIdentifier() {
        // Add any version or ext parameters
        if (getRequest().getVersion() != null || getRequest().getExt() != null) {
            final List<String> query = new ArrayList<>();

            final Version v = getRequest().getVersion();
            if (v != null) {
                query.add("version=" + v.instant().getEpochSecond());
            }

            if (getExtensionGraphName() != null) {
                query.add("ext=" + getRequest().getExt());
            } else if (DESCRIPTION.equals(getRequest().getExt())) {
                query.add("ext=description");
            }
            return getIdentifier() + "?" + join("&", query);
        }
        return getIdentifier();
    }

    private String getBaseBinaryIdentifier() {
        // Add the version parameter, if present
        final Version version = getRequest().getVersion();
        if (version != null) {
            return getIdentifier() + "?version=" + version.instant().getEpochSecond();
        }
        return getIdentifier();
    }

    private void addAllowHeaders(final ResponseBuilder builder) {
        if (isMemento) {
            builder.header(ALLOW, join(",", GET, HEAD, OPTIONS));
        } else if (getExtensionGraphName() != null) {
            builder.header(ALLOW, join(",", GET, HEAD, OPTIONS, PATCH));
        } else if (LDP.NonRDFSource.equals(getResource().getInteractionModel())) {
            if (getRequest().getExt() != null) {
                builder.header(ALLOW, join(",", GET, HEAD, OPTIONS, PATCH, PUT, DELETE));
            } else {
                builder.header(ALLOW, join(",", GET, HEAD, OPTIONS, PUT, DELETE));
            }
        } else if (LDP.RDFSource.equals(getResource().getInteractionModel())) {
            builder.header(ALLOW, join(",", GET, HEAD, OPTIONS, PATCH, PUT, DELETE));
        } else {
            builder.header(ALLOW, join(",", GET, HEAD, OPTIONS, PATCH, PUT, DELETE, POST));
        }
    }

    private ResponseBuilder getLdpRs(final ResponseBuilder builder, final Lang syntax,
            final Node profile) {
        final Prefer prefer = getRequest().getPrefer();

        // Check for a cache hit
        final EntityTag etag = generateEtag(getResource().getRevision(), weakEtags);
        checkCache(getResource().getModified(), etag);
        builder.tag(etag);
        addAllowHeaders(builder);

        if (prefer != null) {
            builder.header(PREFERENCE_APPLIED,
                    PREFER_RETURN + "=" + prefer.getPreference().orElse(PREFER_REPRESENTATION));
            if (prefer.getPreference().filter(PREFER_MINIMAL::equals).isPresent()) {
                return builder.status(NO_CONTENT);
            }
        }

        // Short circuit HEAD requests
        if (HEAD.equals(getRequest().getMethod())) {
            return builder;
        }

        // Read the RDF content from storage now, so that it is read within any transaction that spans this
        // request. Only the serialization is deferred until the response body is written.
        final List<Triple> triples;
        try (final Stream<Quad> stream = getResource().stream(getPreferredGraphs(prefer))) {
            triples = stream.map(Quad::asTriple)
                .map(unskolemizeTriples(getServices().getResourceService(), getBaseUrl())).toList();
        }
        final Node jsonLdProfile = getJsonLdProfile(profile);
        return builder.entity((StreamingOutput) out ->
                getServices().getIOService().write(triples.stream(), out, syntax, getIdentifier(), jsonLdProfile));
    }

    // Don't allow triples from other graphs
    private Set<Node> getPreferredGraphs(final Prefer prefer) {
        final Set<Node> p = triplePreferences(prefer);
        // Remove non-current extension graphs
        p.removeAll(getNonCurrentGraphNames());
        return p;
    }

    private Node getJsonLdProfile(final Node profile) {
        if (profile != null) {
            return profile;
        }
        return getDefaultProfile(defaultJsonLdProfile);
    }

    private ResponseBuilder getLdpNr(final ResponseBuilder builder) {

        final Instant modified = getResource().getModified();
        final EntityTag etag = generateEtag(getResource().getRevision());
        checkCache(modified, etag);

        final Node dsid = getResource().getBinaryMetadata().map(BinaryMetadata::getIdentifier).orElse(null);

        // Add standard headers
        builder.header(ACCEPT_RANGES, "bytes").tag(etag);
        addAllowHeaders(builder);

        // Short circuit HEAD requests: the Range header applies only to GET (RFC 9110, Section 14.2)
        if (HEAD.equals(getRequest().getMethod())) {
            return builder;
        }

        // Open the binary content now, so that any storage error is reported with a proper error response.
        // The content itself is streamed when the response body is written: binary storage does not
        // take part in a transaction, and binaries may be too large to hold in memory.
        final Binary binary = getServices().getBinaryService().get(dsid);
        final InputStream in = getBinaryStream(binary, builder, etag, modified);
        return builder.entity((StreamingOutput) out -> copy(in, out));
    }

    private static void copy(final InputStream from, final OutputStream to) throws IOException {
        if (from != null) {
            from.transferTo(to);
            from.close();
        } else {
            throw new InternalServerErrorException("Invalid data stream");
        }
    }

    /**
     * Open the binary content, applying any Range header as defined by RFC 9110, Section 14.
     *
     * <p>
     * A satisfiable range yields a 206 (Partial Content) response with a Content-Range header; an unsatisfiable
     * one, a 416 (Range Not Satisfiable) response. The full content is sent if there is no single byte range,
     * if an If-Range validator does not match or if the content is empty.
     */
    private InputStream getBinaryStream(final Binary binary, final ResponseBuilder builder, final EntityTag etag,
            final Instant modified) {
        final Range range = getRequest().getRange();
        if (range != null && checkIfRange(getRequest().getHeaders().getFirst(IF_RANGE), etag, modified)) {
            final long size = binary.size();
            if (size > 0) {
                final Range segment = range.resolve(size).orElseThrow(() -> new ClientErrorException(
                            status(REQUESTED_RANGE_NOT_SATISFIABLE).header(CONTENT_RANGE, "bytes */" + size).build()));
                builder.status(PARTIAL_CONTENT)
                    .header(CONTENT_RANGE, "bytes " + segment.first() + "-" + segment.last() + "/" + size);
                return binary.getContent(segment.first(), segment.last());
            }
        }
        return binary.getContent();
    }

    private String buildVaryHeader(final boolean isLdpRs) {
        final List<String> variants = new ArrayList<>();
        variants.add(ACCEPT);
        variants.add(ORIGIN);
        if (!isMemento) {
            variants.add(ACCEPT_DATETIME);
        }
        if (isLdpRs && (getRequest().getExt() == null || DESCRIPTION.equals(getRequest().getExt()))) {
            variants.add(PREFER);
        }

        return join(",", variants);
    }

    private void addLdpHeaders(final ResponseBuilder builder, final Node model) {
        ldpResourceTypes(model).forEach(type -> {
            builder.link(type.getURI(), Link.TYPE);
            // Mementos don't accept POST or PATCH
            if (LDP.Container.equals(type) && !isMemento) {
                final List<Lang> rdfSyntaxes = getServices().getIOService().supportedWriteSyntaxes();
                final Stream<String> allSyntaxes = concat(rdfSyntaxes.stream().map(Lang::getHeaderString),
                        of(WILDCARD));

                builder.header(ACCEPT_POST, allSyntaxes.collect(joining(",")));
            } else if (LDP.Resource.equals(type) && !isMemento) {
                builder.header(ACCEPT_PATCH, getServices().getIOService().supportedUpdateSyntaxes().stream()
                        .map(Lang::getHeaderString).collect(joining(",")));
            }
        });
    }

    private void handleTrailingSlashRedirection(final Resource resource) {
        if (getRequest().hasTrailingSlash() && !isContainer(resource.getInteractionModel())) {
            throw new RedirectionException(303,
                    UriBuilder.fromUri(getBaseUrl()).path(normalizePath(getRequest().getPath())).build());
        } else if (!getRequest().hasTrailingSlash() && !getRequest().getPath().isEmpty()
                && isContainer(resource.getInteractionModel())) {
            throw new RedirectionException(303,
                    UriBuilder.fromUri(getBaseUrl()).path(normalizePath(getRequest().getPath()) + "/").build());
        }
    }
}

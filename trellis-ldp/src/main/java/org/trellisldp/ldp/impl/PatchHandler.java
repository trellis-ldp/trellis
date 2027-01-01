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

import static jakarta.ws.rs.HttpMethod.*;
import static jakarta.ws.rs.core.MediaType.TEXT_PLAIN_TYPE;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.CREATED;
import static jakarta.ws.rs.core.Response.Status.GONE;
import static jakarta.ws.rs.core.Response.Status.NO_CONTENT;
import static jakarta.ws.rs.core.Response.ok;
import static jakarta.ws.rs.core.Response.status;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.http.HttpConstants.PREFERENCE_APPLIED;
import static org.trellisldp.http.Prefer.PREFER_REPRESENTATION;
import static org.trellisldp.http.impl.HttpUtils.constraintViolation;
import static org.trellisldp.http.impl.HttpUtils.exists;
import static org.trellisldp.http.impl.HttpUtils.getDefaultProfile;
import static org.trellisldp.http.impl.HttpUtils.getProfile;
import static org.trellisldp.http.impl.HttpUtils.getSyntax;
import static org.trellisldp.http.impl.HttpUtils.isLdpType;
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;
import static org.trellisldp.http.impl.HttpUtils.skolemizeTriples;
import static org.trellisldp.http.impl.HttpUtils.unskolemizeTriples;
import static org.trellisldp.vocabulary.Trellis.PreferUserManaged;
import static org.trellisldp.vocabulary.Trellis.UnsupportedInteractionModel;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotAllowedException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import jakarta.ws.rs.core.StreamingOutput;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.graph.GraphFactory;
import org.slf4j.Logger;
import org.trellisldp.api.ConstraintService;
import org.trellisldp.api.ConstraintViolation;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.api.TrellisUtils;
import org.trellisldp.http.Prefer;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.impl.HttpUtils;
import org.trellisldp.ldp.LdpRequest;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.LDP;

/**
 * The PATCH response builder.
 *
 * @author acoburn
 */
public class PatchHandler extends MutatingLdpHandler {

    private static final Logger LOGGER = getLogger(PatchHandler.class);

    private final String updateBody;
    private final Lang syntax;
    private final String preference;
    private final String defaultJsonLdProfile;
    private final boolean supportsCreate;
    private final Node internalId;

    /**
     * Create a handler for PATCH operations.
     *
     * @param req the LDP request
     * @param updateBody the sparql update body
     * @param trellis the Trellis application bundle
     * @param extensions the extension graph mapping
     * @param supportsCreate whether the handler supports create operations
     * @param defaultJsonLdProfile a user-supplied default JSON-LD profile
     * @param baseUrl the base URL
     */
    public PatchHandler(final LdpRequest req, final String updateBody, final ServiceBundler trellis,
            final Map<String, Node> extensions, final boolean supportsCreate, final String defaultJsonLdProfile,
            final String baseUrl) {
        super(req, trellis, extensions, baseUrl);

        this.updateBody = updateBody;
        this.syntax = getServices().getIOService().supportedUpdateSyntaxes().stream()
            .filter(s -> supportsContentType(s, req.getContentType())).findFirst().orElse(null);
        this.defaultJsonLdProfile = defaultJsonLdProfile;
        this.preference = getPreference(req.getPrefer());
        this.supportsCreate = supportsCreate;
        this.internalId = trellis.getResourceService()
            .getResourceIdentifier(getRequestBaseUrl(req, baseUrl), req.getPath());
    }

    /**
     * Initialze the handler with a Trellis resource.
     *
     * @param parent the parent resource
     * @param resource the Trellis resource
     * @return a response builder
     */
    public ResponseBuilder initialize(final Resource parent, final Resource resource) {

        if (!supportsCreate && MISSING_RESOURCE.equals(resource)) {
            // Can't patch non-existent resources
            throw new NotFoundException();
        } else if (!supportsCreate && DELETED_RESOURCE.equals(resource)) {
            // Can't patch non-existent resources
            throw new ClientErrorException(GONE);
        } else if (updateBody == null) {
            throw new BadRequestException("Missing body for update");
        } else if (!supportsInteractionModel(LDP.RDFSource)) {
            throw new BadRequestException(status(BAD_REQUEST)
                .link(UnsupportedInteractionModel.getURI(), LDP.constrainedBy.getURI())
                .entity("Unsupported interaction model provided").type(TEXT_PLAIN_TYPE).build());
        } else if (syntax == null) {
            // Get the incoming syntax and check that the underlying I/O service supports it
            LOGGER.debug("Content-Type: {} not supported", getRequest().getContentType());
            throw new NotSupportedException();
        }
        // Check the cache headers
        if (exists(resource)) {
            if (LDP.NonRDFSource.equals(resource.getInteractionModel()) && getRequest().getExt() == null) {
                throw new NotAllowedException(GET, new String[]{HEAD, OPTIONS, PUT, DELETE});
            }

            checkCache(resource.getModified(), generateEtag(resource.getRevision()));

            setResource(resource);
            resource.getContainer().ifPresent(p -> setParent(parent));
        } else {
            checkParent(parent, internalId);
            setResource(null);
            setParent(parent);
        }
        return ok();
    }

    /**
     * Update the resource in the persistence layer.
     *
     * @param builder the Trellis response builder
     * @return the response builder
     */
    public ResponseBuilder updateResource(final ResponseBuilder builder) {
        LOGGER.debug("Updating {} via PATCH", getIdentifier());

        // Add the LDP link types
        if (getExtensionGraphName() != null) {
            getLinkTypes(LDP.RDFSource).forEach(type -> builder.link(type, Link.TYPE));
        } else {
            getLinkTypes(getLdpType()).forEach(type -> builder.link(type, Link.TYPE));
        }

        final DatasetGraph mutable = DatasetGraphFactory.create();
        final DatasetGraph immutable = DatasetGraphFactory.create();

        try {
            return assembleResponse(mutable, immutable, builder);
        } finally {
            mutable.close();
            immutable.close();
        }
    }

    @Override
    protected Node getInternalId() {
        return getResource() != null ? getResource().getIdentifier() : internalId;
    }

    @Override
    protected String getIdentifier() {
        final boolean isContainer = getResource() != null && HttpUtils.isContainer(getResource().getInteractionModel());
        final String iri = super.getIdentifier();
        return iri + (isContainer && !iri.endsWith("/") ? "/" : "")
            + (getExtensionGraphName() != null ? "?ext=" + getRequest().getExt() : "");
    }

    private List<Triple> updateGraph(final Lang syntax, final Node graphName) {
        // Update existing graph
        final Graph graph = GraphFactory.createDefaultGraph();
        try {
            if (getResource() != null) {
                try (final Stream<Quad> stream = getResource().stream(graphName)) {
                    stream.map(Quad::asTriple)
                          .map(unskolemizeTriples(getServices().getResourceService(), getBaseUrl()))
                          .forEachOrdered(graph::add);
                }
            }

            getServices().getIOService().update(graph, updateBody, syntax, getIdentifier());
            return graph.stream().filter(triple -> !isLdpType(triple)).toList();
        } catch (final RuntimeException ex) {
            throw new TrellisRuntimeException("Error updating graph", ex);
        }
    }

    private Node getLdpType() {
        return getResource() != null ? getResource().getInteractionModel() : LDP.RDFSource;
    }

    private ResponseBuilder assembleResponse(final DatasetGraph mutable,
            final DatasetGraph immutable, final ResponseBuilder builder) {

        final Node ext = getExtensionGraphName();
        final Node graphName = ext != null ? ext : PreferUserManaged;

        // Put triples in buffer, short-circuit on exception
        final List<Triple> triples;
        try {
            triples = updateGraph(syntax, graphName);
        } catch (final TrellisRuntimeException ex) {
            // The parser's message may describe its implementation, so it is logged rather than returned
            LOGGER.debug("Invalid update in the request body: {}", ex.getMessage());
            throw new BadRequestException("The request body is not a valid " + syntax.getName(), ex);
        }

        triples.stream().map(skolemizeTriples(getServices().getResourceService(), getBaseUrl()))
            .map(triple -> Quad.create(graphName, triple.getSubject(), triple.getPredicate(), triple.getObject()))
            .forEachOrdered(mutable::add);

        // Check any constraints on the resulting dataset
        final List<ConstraintViolation> violations = new ArrayList<>();
        getServices().getConstraintServices()
            .forEach(svc -> handleConstraintViolation(svc, getInternalId(), mutable, graphName, getLdpType())
                    .forEach(violations::add));

        // Short-ciruit if there is a constraint violation
        if (!violations.isEmpty()) {
            throw constraintViolation(violations, getServices().getIOService(), Lang.TURTLE, getIdentifier());
        }

        // When updating one particular graph, be sure to add the other category to the dataset
        if (getResource() != null) {
            try (final Stream<Quad> remaining = getResource().stream(getNonCurrentGraphNames())) {
                remaining.forEachOrdered(mutable::add);
            }
        }

        // Collect the audit data
        getAuditQuadData().forEachOrdered(immutable::add);

        final Metadata metadata;
        if (getResource() == null) {
            metadata = metadataBuilder(getInternalId(), LDP.RDFSource, mutable)
                .container(TrellisUtils.getContainer(getInternalId()).orElse(null)).build();
        } else {
            final Metadata.Builder mbuilder = metadataBuilder(getResource().getIdentifier(),
                    getResource().getInteractionModel(), mutable);
            getResource().getContainer().ifPresent(mbuilder::container);
            getResource().getBinaryMetadata().ifPresent(mbuilder::binary);
            mbuilder.revision(getResource().getRevision());
            metadata = mbuilder.build();
        }

        createOrReplace(metadata, mutable, immutable);
        emitNotification(metadata.getIdentifier(), getResource() == null ? AS.Create : AS.Update, getLdpType(),
                metadata.getRevision().orElse(null));

        final Lang outputSyntax = getSyntax(getServices().getIOService(),
                getRequest().getAcceptableMediaTypes(), null);
        if (preference != null) {
            final Node profile = getResponseProfile(outputSyntax);
            // Prepare the representation now; only the serialization is deferred until the body is written
            final List<Triple> representation = triples.stream()
                .map(unskolemizeTriples(getServices().getResourceService(), getBaseUrl())).toList();
            return builder.header(PREFERENCE_APPLIED, "return=representation")
                .type(outputSyntax.getHeaderString()).entity((StreamingOutput) out ->
                    getServices().getIOService().write(representation.stream(), out, outputSyntax, getIdentifier(),
                        profile));
        }
        return builder.status(getResource() == null ? CREATED : NO_CONTENT);
    }

    private Node getResponseProfile(final Lang outputSyntax) {
        final Node profile = getProfile(getRequest().getAcceptableMediaTypes(), outputSyntax);
        if (profile != null) {
            return profile;
        }
        return getDefaultProfile(defaultJsonLdProfile);
    }

    static Stream<ConstraintViolation> handleConstraintViolation(final ConstraintService service,
            final Node identifier, final DatasetGraph dataset, final Node graphName, final Node interactionModel) {
        final Node model = PreferUserManaged.equals(graphName) ? interactionModel : LDP.RDFSource;
        return service.constrainedBy(identifier, model, dataset.getGraph(graphName));
    }

    static Stream<String> getLinkTypes(final Node ldpType) {
        if (LDP.NonRDFSource.equals(ldpType)) {
            return ldpResourceTypes(LDP.RDFSource).map(Node::getURI);
        }
        return ldpResourceTypes(ldpType).map(Node::getURI);
    }

    static String getPreference(final Prefer prefer) {
        if (prefer != null) {
            return prefer.getPreference().filter(PREFER_REPRESENTATION::equals).orElse(null);
        }
        return null;
    }

    static boolean supportsContentType(final Lang syntax, final String contentType) {
        if (contentType != null) {
            final MediaType mediaType = MediaType.valueOf(contentType);
            return mediaType.isCompatible(MediaType.valueOf(syntax.getHeaderString())) &&
                !mediaType.isWildcardSubtype() && !mediaType.isWildcardType();
        }
        return false;
    }
}

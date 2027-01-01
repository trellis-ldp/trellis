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

import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static java.util.function.Predicate.isEqual;
import static java.util.stream.Collectors.toSet;
import static org.apache.jena.atlas.iterator.Iter.asStream;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_VERSIONING;
import static org.trellisldp.http.impl.HttpUtils.*;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response.ResponseBuilder;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.slf4j.Logger;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.ConstraintViolation;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.Session;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.api.TrellisUtils;
import org.trellisldp.http.HttpSession;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.SimpleNotification;
import org.trellisldp.ldp.LdpRequest;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.PROV;
import org.trellisldp.vocabulary.Trellis;

/**
 * A common base class for PUT/POST requests.
 *
 * @author acoburn
 */
class MutatingLdpHandler extends BaseLdpHandler {

    private static final Logger LOGGER = getLogger(MutatingLdpHandler.class);
    private static final Set<Node> IGNORE = Set.of(LDP.PreferContainment, LDP.PreferMembership,
            Trellis.PreferServerManaged, Trellis.PreferUserManaged);

    private final Session session;
    private final InputStream entity;
    private final boolean versioningEnabled;

    private Resource parent;

    /**
     * Create a base handler for a mutating LDP response.
     *
     * @param req the LDP request
     * @param trellis the Trellis application bundle
     * @param extensions the extension mapping
     * @param baseUrl the base URL
     */
    protected MutatingLdpHandler(final LdpRequest req, final ServiceBundler trellis,
            final Map<String, Node> extensions, final String baseUrl) {
        this(req, trellis, extensions, baseUrl, null);
    }

    /**
     * Create a base handler for a mutating LDP response.
     *
     * @param req the LDP request
     * @param trellis the Trellis application bundle
     * @param extensions the extension mapping
     * @param baseUrl the base URL
     * @param entity the entity
     */
    protected MutatingLdpHandler(final LdpRequest req, final ServiceBundler trellis,
            final Map<String, Node> extensions, final String baseUrl, final InputStream entity) {
        super(req, trellis, extensions, baseUrl);
        this.entity = entity;
        this.session = HttpSession.from(req.getSecurityContext());
        this.versioningEnabled = getConfig().getOptionalValue(CONFIG_HTTP_VERSIONING, Boolean.class)
            .orElse(Boolean.TRUE);
    }

    protected void setParent(final Resource parent) {
        this.parent = parent;
    }

    /**
     * Check that a new resource has an existing container as its parent.
     * @param parent the parent resource
     * @param identifier the identifier of the new resource
     * @throws ClientErrorException if the parent is not an existing container
     */
    protected static void checkParent(final Resource parent, final Node identifier) {
        // The root resource has no parent
        if (TrellisUtils.getContainer(identifier).isPresent()
                && (!exists(parent) || !isContainer(parent.getInteractionModel()))) {
            throw new ClientErrorException("The parent of a new resource must be an existing container", CONFLICT);
        }
    }

    protected Node getParentIdentifier() {
        if (parent != null) {
            return parent.getIdentifier();
        }
        return null;
    }

    protected Node getParentModel() {
        if (parent != null) {
            return parent.getInteractionModel();
        }
        return null;
    }

    /**
     * Update the memento resource.
     *
     * @param builder the Trellis response builder
     * @return the response builder
     */
    public ResponseBuilder updateMemento(final ResponseBuilder builder) {
        if (versioningEnabled) {
            try {
                getServices().getMementoService().put(getServices().getResourceService(), getInternalId());
            } catch (final RuntimeException ex) {
                LOGGER.warn("Unable to store memento for {}: {}", getInternalId(), ex.getMessage());
            }
        }
        return builder;
    }

    /**
     * Get the Trellis session for this interaction.
     * @return the session
     */
    protected Session getSession() {
        return session;
    }

    /**
     * Get the internal IRI for the resource.
     * @return the resource IRI
     */
    protected Node getInternalId() {
        return getResource().getIdentifier();
    }

    /**
     * Read an entity into the provided {@link DatasetGraph}.
     * @param graphName the target graph
     * @param syntax the entity syntax
     * @param dataset the dataset
     */
    protected void readEntityIntoDataset(final Node graphName, final Lang syntax, final DatasetGraph dataset) {
        try (final InputStream in = new ByteArrayInputStream(entity.readAllBytes())) {
            getServices().getIOService().read(in, syntax, getIdentifier())
                .map(skolemizeTriples(getServices().getResourceService(), getBaseUrl()))
                .filter(triple -> !isLdpType(triple))
                .filter(triple -> !LDP.contains.equals(triple.getPredicate())).map(triple ->
                        Quad.create(graphName, triple.getSubject(), triple.getPredicate(), triple.getObject()))
                .forEachOrdered(dataset::add);
        } catch (final IOException ex) {
            // The parser's message may describe its implementation, so it is logged rather than returned
            LOGGER.debug("Error reading the request body: {}", ex.getMessage());
            throw new BadRequestException("Unable to read the request body", ex);
        } catch (final TrellisRuntimeException ex) {
            LOGGER.debug("Invalid RDF in the request body: {}", ex.getMessage());
            throw new BadRequestException("The request body is not valid " + syntax.getName(), ex);
        }
    }

    /**
     * Emit notifications for the change.
     * @param identifier the resource identifier
     * @param activityType the activity type
     * @param resourceType the resource type
     * @param revision the resource revision
     */
    protected void emitNotification(final Node identifier, final Node activityType,
            final Node resourceType, final String revision) {
        // Always notify about updates for the resource in question
        final Node notificationResourceType = getExtensionGraphName() != null ? LDP.RDFSource : resourceType;
        getServices().getNotificationService().emit(new SimpleNotification(getUrl(identifier, resourceType),
                    getSession().getAgent(), List.of(PROV.Activity, activityType),
                    ldpResourceTypes(notificationResourceType).toList(),
                    revision != null ? generateEtag(revision).getValue() : null));

        // Further notifications are only relevant for non-extension resources
        if (getExtensionGraphName() == null) {
            // If this was an update and the parent is an ldp:IndirectContainer,
            // notify about the member resource (if it exists)
            if (AS.Update.equals(activityType) && LDP.IndirectContainer.equals(getParentModel())) {
                emitMembershipUpdateNotification();
            // If this was a creation or deletion, and the parent is some form of container,
            // notify about the parent resource, too
            } else if (AS.Create.equals(activityType) || AS.Delete.equals(activityType)) {
                final Node model = getParentModel();
                final Node id = getParentIdentifier();
                if (isContainer(model)) {
                    getServices().getNotificationService().emit(new SimpleNotification(getUrl(id, model),
                                    getSession().getAgent(), List.of(PROV.Activity, AS.Update),
                                    ldpResourceTypes(model).toList(),
                                    generateEtag(parent.getRevision()).getValue()));
                    getServices().getResourceService().touch(id);
                    // If the parent's membership resource is different than the parent itself,
                    // notify about that membership resource, too (if it exists)
                    if (!parent.getMembershipResource().map(TrellisUtils::normalizeIdentifier).filter(isEqual(id))
                            .isPresent()) {
                        emitMembershipUpdateNotification();
                    }
                }
            }
        }
    }

    /**
     * Check the constraints of a graph.
     * @param graph the graph
     * @param type the LDP interaction model
     * @param syntax the output syntax
     */
    protected void checkConstraint(final Graph graph, final Node type, final Lang syntax) {
        final List<ConstraintViolation> violations = new ArrayList<>();
        getServices().getConstraintServices().forEach(svc -> svc.constrainedBy(getInternalId(), type, graph)
                .forEach(violations::add));
        if (!violations.isEmpty()) {
            throw constraintViolation(violations, getServices().getIOService(), syntax, getIdentifier());
        }
    }

    protected void persistBinaryContent(final BinaryMetadata metadata) {
        if (metadata != null) {
            getServices().getBinaryService().setContent(metadata, entity);
        }
    }

    protected Metadata.Builder metadataBuilder(final Node identifier, final Node ixnModel, final DatasetGraph mutable) {
        final Metadata.Builder builder = Metadata.builder(identifier).interactionModel(ixnModel)
            .agent(getSession().getAgent());
        final Graph graph = mutable.getGraph(Trellis.PreferUserManaged);
        graph.stream(null, LDP.membershipResource, null)
            .filter(triple -> matchIdentifier(triple.getSubject(), identifier)).findFirst().map(Triple::getObject)
            .filter(Node::isURI).ifPresent(builder::membershipResource);
        graph.stream(null, LDP.hasMemberRelation, null)
            .filter(triple -> matchIdentifier(triple.getSubject(), identifier)).findFirst().map(Triple::getObject)
            .filter(Node::isURI).ifPresent(builder::memberRelation);
        graph.stream(null, LDP.isMemberOfRelation, null)
            .filter(triple -> matchIdentifier(triple.getSubject(), identifier)).findFirst().map(Triple::getObject)
            .filter(Node::isURI).ifPresent(builder::memberOfRelation);
        graph.stream(null, LDP.insertedContentRelation, null)
            .filter(triple -> matchIdentifier(triple.getSubject(), identifier)).findFirst().map(Triple::getObject)
            .filter(Node::isURI).ifPresent(builder::insertedContentRelation);
        builder.metadataGraphNames(asStream(mutable.listGraphNodes()).filter(Node::isURI)
                .filter(name -> !IGNORE.contains(name)).collect(toSet()));
        return builder;
    }

    protected void createOrReplace(final Metadata metadata, final DatasetGraph mutable, final DatasetGraph immutable) {
        if (getResource() == null) {
            LOGGER.debug("Creating new resource {}", metadata.getIdentifier());
            handleResourceCreation(metadata, mutable, immutable);
        } else {
            LOGGER.debug("Replacing old resource {}", metadata.getIdentifier());
            handleResourceReplacement(metadata, mutable, immutable);
        }
    }

    protected void handleResourceCreation(final Metadata metadata, final DatasetGraph mutable,
            final DatasetGraph immutable) {
        getServices().getResourceService().create(metadata, mutable);
        getServices().getResourceService().add(metadata.getIdentifier(), immutable);
    }

    protected void handleResourceReplacement(final Metadata metadata, final DatasetGraph mutable,
            final DatasetGraph immutable) {
        getServices().getResourceService().replace(metadata, mutable);
        getServices().getResourceService().add(metadata.getIdentifier(), immutable);
    }

    private List<Quad> auditQuads() {
        if (getResource() != null) {
            return getServices().getAuditService().update(getInternalId(), getSession());
        }
        return getServices().getAuditService().creation(getInternalId(), getSession());
    }

    protected Stream<Quad> getAuditQuadData() {
        return auditQuads().stream()
                .map(skolemizeQuads(getServices().getResourceService(), getBaseUrl()));
    }

    /*
     * Emit update notifications for the membership resource, if it exists.
     */
    private void emitMembershipUpdateNotification() {
        final Node membershipResource = parent.getMembershipResource().map(TrellisUtils::normalizeIdentifier)
            .orElse(null);
        if (membershipResource != null) {
            getServices().getResourceService().touch(membershipResource);
            final Resource res = getServices().getResourceService().get(membershipResource);
            if (res.getIdentifier() != null) {
                getServices().getNotificationService()
                    .emit(new SimpleNotification(getUrl(res.getIdentifier(), res.getInteractionModel()),
                            getSession().getAgent(), List.of(PROV.Activity, AS.Update),
                            ldpResourceTypes(res.getInteractionModel()).toList(),
                            generateEtag(res.getRevision()).getValue()));
            }
        }
    }

    /*
     * Convert an internal identifier to an external identifier, suitable for notifications.
     */
    private String getUrl(final Node identifier, final Node interactionModel) {
        final String url = getServices().getResourceService().toExternal(identifier, getBaseUrl()).getURI();
        final String modifiedUrl = url + (!url.endsWith("/") && isContainer(interactionModel) ? "/" : "");
        final String ext = getRequest().getExt();
        return ext != null ? modifiedUrl + "?ext=" + ext : modifiedUrl;
    }
}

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
package org.trellisldp.webdav.impl;

import static java.util.stream.Collectors.joining;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.toDataset;

import jakarta.ws.rs.core.PathSegment;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import org.apache.commons.rdf.api.BlankNodeOrIRI;
import org.apache.commons.rdf.api.Dataset;
import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.Quad;
import org.apache.commons.rdf.api.RDF;
import org.slf4j.Logger;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.RDFFactory;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.common.ServiceBundler;
import org.trellisldp.common.SimpleNotification;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.PROV;
import org.trellisldp.vocabulary.Trellis;

/**
 * Utility functions for the WebDAV API.
 */
public final class WebDAVUtils {

    private static final Logger LOGGER = getLogger(WebDAVUtils.class);
    private static final RDF rdf = RDFFactory.getInstance();

    /**
     * Recursively delete resources under the given identifier.
     * @param services the trellis services
     * @param session the session
     * @param identifier the identifier
     * @param baseUrl the baseURL
     */
    public static void recursiveDelete(final ServiceBundler services, final Session session, final IRI identifier,
            final String baseUrl) {
        final List<IRI> resources;
        try (final Stream<Quad> stream = services.getResourceService().get(identifier).stream(LDP.PreferContainment)) {
            resources = stream.map(Quad::getObject).filter(IRI.class::isInstance).map(IRI.class::cast)
                .toList();
        }
        resources.forEach(id -> recursiveDelete(services, session, id, baseUrl));
        for (final IRI id : resources) {
            final Dataset immutable = rdf.createDataset();
            try {
                services.getAuditService().creation(id, session).stream()
                    .map(skolemizeQuads(services.getResourceService(), baseUrl)).forEachOrdered(immutable::add);
                services.getResourceService().delete(Metadata.builder(id).interactionModel(LDP.Resource)
                        .container(identifier).build());
                services.getResourceService().add(id, immutable);
            } finally {
                closeDataset(immutable);
            }
            services.getNotificationService().emit(new SimpleNotification(externalUrl(id, baseUrl),
                        session.getAgent(), List.of(PROV.Activity, AS.Delete), List.of(LDP.Resource), null));
        }
    }

    /**
     * Close a dataset.
     * @param dataset the dataset
     */
    public static void closeDataset(final Dataset dataset) {
        try {
            dataset.close();
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Error closing dataset", ex);
        }
    }

    /**
     * Recursively copy the resources under the provided identifier.
     * @param services the trellis services
     * @param session the session
     * @param identifier the source identifier
     * @param destination the destination identifier
     * @param baseUrl the baseURL
     */
    public static void recursiveCopy(final ServiceBundler services, final Session session,
            final IRI identifier, final IRI destination, final String baseUrl) {
        recursiveCopy(services, session, services.getResourceService().get(identifier), destination, baseUrl);
    }

    /**
     * Recursively copy the resources under the provided identifier.
     * @param services the trellis service
     * @param session the session
     * @param resource the resource
     * @param destination the destination identifier
     * @param baseUrl the baseURL
     */
    public static void recursiveCopy(final ServiceBundler services, final Session session,
            final Resource resource, final IRI destination, final String baseUrl) {
        final List<IRI> resources = resource.stream(LDP.PreferContainment).map(Quad::getObject)
            .filter(IRI.class::isInstance).map(IRI.class::cast).toList();
        resources.forEach(id -> recursiveCopy(services, session, id,
                    mapDestination(id, resource.getIdentifier(), destination), baseUrl));
        copy(services, session, resource, destination, baseUrl);
    }

    /**
     * Copy the resources under the provided identifier.
     * @param services the trellis services
     * @param session the session
     * @param resource the source identifier
     * @param destination the destination identifier
     * @param baseUrl the baseURL
     */
    public static void depth1Copy(final ServiceBundler services, final Session session,
            final Resource resource, final IRI destination, final String baseUrl) {
        final List<IRI> resources = resource.stream(LDP.PreferContainment).map(Quad::getObject)
            .filter(IRI.class::isInstance).map(IRI.class::cast).toList();
        resources.forEach(id -> copy(services, session, id, mapDestination(id, resource.getIdentifier(), destination),
                    baseUrl));
        copy(services, session, resource, destination, baseUrl);
    }

    /**
     * Copy a resource to another location.
     * @param services the trellis services
     * @param session the session
     * @param identifier the source identifier
     * @param destination the destination identifier
     * @param baseUrl the baseURL
     */
    public static void copy(final ServiceBundler services, final Session session,
            final IRI identifier, final IRI destination, final String baseUrl) {
        copy(services, session, services.getResourceService().get(identifier), destination, baseUrl);
    }

    /**
     * Copy a resource to another location.
     * @param services the trellis services
     * @param session the session
     * @param resource the resource
     * @param destination the destination identifier
     * @param baseUrl the baseURL
     */
    public static void copy(final ServiceBundler services, final Session session,
            final Resource resource, final IRI destination, final String baseUrl) {

        final Metadata.Builder builder = Metadata.builder(destination)
            .interactionModel(resource.getInteractionModel());
        resource.getContainer().ifPresent(builder::container);
        resource.getBinaryMetadata().ifPresent(builder::binary);
        resource.getInsertedContentRelation().ifPresent(builder::insertedContentRelation);
        resource.getMemberOfRelation().ifPresent(builder::memberOfRelation);
        resource.getMemberRelation().ifPresent(builder::memberRelation);
        resource.getMembershipResource().ifPresent(builder::membershipResource);
        builder.metadataGraphNames(resource.getMetadataGraphNames());

        try (final Stream<Quad> stream = resource.stream(Trellis.PreferUserManaged)) {
            LOGGER.debug("Copying {} to {}", resource.getIdentifier(), destination);
            final Dataset mutable = stream.collect(toDataset());
            try {
                services.getResourceService().create(builder.build(), mutable);
            } finally {
                closeDataset(mutable);
            }
        }

        final Dataset immutable = rdf.createDataset();
        try {
            services.getAuditService().creation(resource.getIdentifier(), session).stream()
                .map(skolemizeQuads(services.getResourceService(), baseUrl)).forEachOrdered(immutable::add);
            services.getResourceService().add(resource.getIdentifier(), immutable);
        } finally {
            closeDataset(immutable);
        }
        services.getMementoService().put(services.getResourceService(), resource.getIdentifier());
        services.getNotificationService().emit(new SimpleNotification(externalUrl(destination, baseUrl),
                    session.getAgent(), List.of(PROV.Activity, AS.Create), List.of(resource.getInteractionModel()),
                    null));
    }

    /**
     * Convert quads from an external form to a skolemized form.
     *
     * @param service the resource service
     * @param baseUrl the base URL
     * @return a mapping function
     */
    public static Function<Quad, Quad> skolemizeQuads(final ResourceService service, final String baseUrl) {
        return quad -> rdf.createQuad(quad.getGraphName().orElse(Trellis.PreferUserManaged),
                (BlankNodeOrIRI) service.toInternal(service.skolemize(quad.getSubject()), baseUrl), quad.getPredicate(),
                service.toInternal(service.skolemize(quad.getObject()), baseUrl));
    }

    /**
     * Get the last path segment.
     * @param segments the path segments
     * @return the path
     */
    public static String getLastSegment(final List<PathSegment> segments) {
        if (segments.isEmpty()) {
            return "";
        }
        return segments.get(segments.size() - 1).getPath();
    }

    /**
     * From a list of segments, use all but the last item, joined in a String.
     * @param segments the path segments
     * @return the path
     */
    public static String getAllButLastSegment(final List<PathSegment> segments) {
        if (segments.isEmpty()) {
            return "";
        }
        return segments.subList(0, segments.size() - 1).stream().map(PathSegment::getPath)
                    .collect(joining("/"));
    }

    /**
     * Generate an external URL for the given location and baseURL.
     *
     * @param identifier the resource identifier
     * @param baseUrl the baseURL
     * @return the external URL
     */
    public static String externalUrl(final IRI identifier, final String baseUrl) {
        if (baseUrl.endsWith("/")) {
            return replaceOnce(identifier.getIRIString(), TRELLIS_DATA_PREFIX, baseUrl);
        }
        return replaceOnce(identifier.getIRIString(), TRELLIS_DATA_PREFIX, baseUrl + "/");
    }

    static String replaceOnce(final String text, final String search, final String replacement) {
        final int index = search.isEmpty() ? -1 : text.indexOf(search);
        if (index < 0) {
            return text;
        }
        return text.substring(0, index) + replacement + text.substring(index + search.length());
    }

    private static IRI mapDestination(final IRI child, final IRI parent, final IRI parentDestination) {
        final String childDestination = replaceOnce(child.getIRIString(), parent.getIRIString(),
                parentDestination.getIRIString());
        return rdf.createIRI(childDestination);
    }

    private WebDAVUtils() {
        // prevent instantiation
    }
}

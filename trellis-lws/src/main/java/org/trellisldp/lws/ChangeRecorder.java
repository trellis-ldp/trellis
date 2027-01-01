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

import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.http.impl.HttpUtils.exists;
import static org.trellisldp.http.impl.HttpUtils.skolemizeQuads;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.slf4j.Logger;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.NotificationService;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.http.SimpleNotification;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.PROV;

/**
 * Records the changes that a request or a background job makes: in the audit log, as notifications and as versions of
 * the resource.
 */
@ApplicationScoped
class ChangeRecorder {

    private static final Logger LOGGER = getLogger(ChangeRecorder.class);

    @Inject
    ResourceService resourceService;

    @Inject
    AuditService auditService;

    @Inject
    NotificationService notificationService;

    @Inject
    MementoService mementoService;

    @Inject
    LwsAddressing addressing;

    /**
     * Record that a resource was created. Call this after the resource has been stored.
     *
     * @param context the request
     * @param identifier the identifier of the resource
     * @param model the interaction model of the resource
     */
    void created(final RequestContext context, final Node identifier, final Node model) {
        audit(context.baseUrl(), identifier, auditService.creation(identifier, context.getSession()));
        addVersion(context, identifier);
        notify(context.getSession(), context.baseUrl(), identifier, AS.Create, model, null);
    }

    /**
     * Record that a resource was deleted. Call this after the resource has been deleted.
     *
     * @param context the request
     * @param resource the resource, as it was before
     */
    void deleted(final RequestContext context, final Resource resource) {
        deleted(context.getSession(), context.baseUrl(), resource);
    }

    /**
     * Record that a resource was deleted. Call this after the resource has been deleted.
     *
     * @param session the session of the agent that requested the deletion
     * @param baseUrl the base URL of the server, with a trailing slash
     * @param resource the resource, as it was before
     */
    void deleted(final Session session, final String baseUrl, final Resource resource) {
        audit(baseUrl, resource.getIdentifier(), auditService.deletion(resource.getIdentifier(), session));
        notify(session, baseUrl, resource.getIdentifier(), AS.Delete, resource.getInteractionModel(),
                RequestContext.getEntityTag(resource).getValue());
    }

    /**
     * Record that the content or the description of a resource was changed. Call this after the resource has been
     * stored.
     *
     * @param context the request
     * @param identifier the identifier of the resource
     */
    void updated(final RequestContext context, final Node identifier) {
        audit(context.baseUrl(), identifier, auditService.update(identifier, context.getSession()));
        addVersion(context, identifier);
        notifyUpdate(context.getSession(), context.baseUrl(), resourceService.get(identifier));
    }

    /**
     * Record that the members of a container have changed.
     *
     * @param context the request
     * @param container the container, with its current state
     */
    void membersChanged(final RequestContext context, final Resource container) {
        membersChanged(context.getSession(), context.baseUrl(), container);
    }

    /**
     * Record that the members of a container have changed.
     *
     * @param session the session of the agent that requested the change
     * @param baseUrl the base URL of the server, with a trailing slash
     * @param container the container, with its current state
     */
    void membersChanged(final Session session, final String baseUrl, final Resource container) {
        notifyUpdate(session, baseUrl, container);
    }

    private void addVersion(final RequestContext context, final Node identifier) {
        if (context.versioning()) {
            try {
                mementoService.put(resourceService, identifier);
            } catch (final RuntimeException ex) {
                // The change itself was successful
                LOGGER.warn("Unable to store a version of {}", identifier, ex);
            }
        }
    }

    private void notifyUpdate(final Session session, final String baseUrl, final Resource resource) {
        if (exists(resource)) {
            notify(session, baseUrl, resource.getIdentifier(), AS.Update, resource.getInteractionModel(),
                    RequestContext.getEntityTag(resource).getValue());
        }
    }

    private void audit(final String baseUrl, final Node identifier, final List<Quad> quads) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            quads.stream().map(skolemizeQuads(resourceService, baseUrl)).forEachOrdered(dataset::add);
            resourceService.add(identifier, dataset);
        } finally {
            dataset.close();
        }
    }

    private void notify(final Session session, final String baseUrl, final Node identifier, final Node activity,
            final Node model, final String state) {
        final Node url = resourceService.toExternal(addressing.toLwsIdentifier(identifier), baseUrl);
        notificationService.emit(new SimpleNotification(url.getURI(), session.getAgent(),
                    List.of(PROV.Activity, activity), ResourceTypes.getLdpTypes(model).toList(), state));
    }
}

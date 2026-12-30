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
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;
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
import org.trellisldp.http.HttpSession;
import org.trellisldp.http.SimpleNotification;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.PROV;

/**
 * Records the changes that a request makes: in the audit log, as notifications and as versions of the resource.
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

    /**
     * Record that a resource was created. Call this after the resource has been stored.
     *
     * @param context the request
     * @param identifier the identifier of the resource
     * @param model the interaction model of the resource
     */
    void created(final RequestContext context, final Node identifier, final Node model) {
        audit(context, identifier, auditService.creation(identifier, getSession(context)));
        addVersion(context, identifier);
        notify(context, identifier, AS.Create, model, null);
    }

    /**
     * Record that a resource was deleted. Call this after the resource has been deleted.
     *
     * @param context the request
     * @param resource the resource, as it was before
     */
    void deleted(final RequestContext context, final Resource resource) {
        audit(context, resource.getIdentifier(),
                auditService.deletion(resource.getIdentifier(), getSession(context)));
        notify(context, resource.getIdentifier(), AS.Delete, resource.getInteractionModel(),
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
        audit(context, identifier, auditService.update(identifier, getSession(context)));
        addVersion(context, identifier);
        notifyUpdate(context, resourceService.get(identifier));
    }

    /**
     * Record that the members of a container have changed.
     *
     * @param context the request
     * @param container the container, with its current state
     */
    void membersChanged(final RequestContext context, final Resource container) {
        notifyUpdate(context, container);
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

    private void notifyUpdate(final RequestContext context, final Resource resource) {
        if (exists(resource)) {
            notify(context, resource.getIdentifier(), AS.Update, resource.getInteractionModel(),
                    RequestContext.getEntityTag(resource).getValue());
        }
    }

    private void audit(final RequestContext context, final Node identifier, final List<Quad> quads) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            quads.stream().map(skolemizeQuads(resourceService, context.baseUrl())).forEachOrdered(dataset::add);
            resourceService.add(identifier, dataset);
        } finally {
            dataset.close();
        }
    }

    private void notify(final RequestContext context, final Node identifier, final Node activity, final Node model,
            final String state) {
        notificationService.emit(new SimpleNotification(context.getUrl(identifier),
                    context.getAgent(), List.of(PROV.Activity, activity), ldpResourceTypes(model).toList(), state));
    }

    private static Session getSession(final RequestContext context) {
        return HttpSession.from(context.request().getSecurityContext());
    }
}

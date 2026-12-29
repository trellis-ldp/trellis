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

import static org.trellisldp.http.impl.HttpUtils.exists;
import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;
import static org.trellisldp.http.impl.HttpUtils.skolemizeQuads;

import java.util.List;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.http.HttpSession;
import org.trellisldp.http.SimpleNotification;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.PROV;

/**
 * Records the changes that a request makes, in the audit log and as notifications.
 */
final class ChangeRecorder {

    private final RequestContext context;
    private final Session session;

    /**
     * Create a recorder for one request.
     *
     * @param context the request
     */
    ChangeRecorder(final RequestContext context) {
        this.context = context;
        this.session = HttpSession.from(context.request().getSecurityContext());
    }

    Node getAgent() {
        return session.getAgent();
    }

    /**
     * Record that a resource was created. Call this after the resource has been stored.
     *
     * @param identifier the identifier of the resource
     * @param model the interaction model of the resource
     */
    void created(final Node identifier, final Node model) {
        audit(identifier, context.services().getAuditService().creation(identifier, session));
        notify(identifier, AS.Create, model, null);
    }

    /**
     * Record that a resource was deleted. Call this after the resource has been deleted.
     *
     * @param resource the resource, as it was before
     */
    void deleted(final Resource resource) {
        audit(resource.getIdentifier(),
                context.services().getAuditService().deletion(resource.getIdentifier(), session));
        notify(resource.getIdentifier(), AS.Delete, resource.getInteractionModel(),
                RequestContext.getEntityTag(resource).getValue());
    }

    /**
     * Record that the content or the description of a resource was changed. Call this after the resource has been
     * stored.
     *
     * @param identifier the identifier of the resource
     */
    void updated(final Node identifier) {
        audit(identifier, context.services().getAuditService().update(identifier, session));
        notifyUpdate(context.services().getResourceService().get(identifier));
    }

    /**
     * Record that the members of a container have changed.
     *
     * @param container the container, with its current state
     */
    void membersChanged(final Resource container) {
        notifyUpdate(container);
    }

    private void notifyUpdate(final Resource resource) {
        if (exists(resource)) {
            notify(resource.getIdentifier(), AS.Update, resource.getInteractionModel(),
                    RequestContext.getEntityTag(resource).getValue());
        }
    }

    private void audit(final Node identifier, final List<Quad> quads) {
        final ResourceService service = context.services().getResourceService();
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            quads.stream().map(skolemizeQuads(service, context.baseUrl())).forEachOrdered(dataset::add);
            service.add(identifier, dataset);
        } finally {
            dataset.close();
        }
    }

    private void notify(final Node identifier, final Node activity, final Node model, final String state) {
        context.services().getNotificationService().emit(new SimpleNotification(context.getUrl(identifier),
                    getAgent(), List.of(PROV.Activity, activity), ldpResourceTypes(model).toList(), state));
    }
}

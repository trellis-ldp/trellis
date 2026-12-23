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
package org.trellisldp.http;

import static java.time.Instant.now;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.trellisldp.api.TrellisUtils.createIRI;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.apache.jena.graph.Node;
import org.trellisldp.api.Notification;

/**
 * A simple Notification implementation.
 */
public class SimpleNotification implements Notification {

    private final Node identifier;
    private final Node object;
    private final Instant created;
    private final Node agent;
    private final String objectState;
    private final List<Node> activityTypes;
    private final List<Node> objectTypes;

    /**
     * Create a new notification.
     * @param object the resource
     * @param agent the agent associated with this notification
     * @param activityTypes the activity types associated with this notification
     * @param objectTypes the rdf types of the resource
     * @param objectState a state indicator for the resource
     */
    public SimpleNotification(final String object, final Node agent, final List<Node> activityTypes,
            final List<Node> objectTypes, final String objectState) {
        this.identifier = createIRI("urn:uuid:" + randomUUID());
        this.created = now();
        this.agent = agent;
        this.activityTypes = activityTypes;
        this.object = createIRI(object);
        this.objectTypes = objectTypes;
        this.objectState = objectState;
    }

    @Override
    public Node getIdentifier() {
        return identifier;
    }

    @Override
    public Collection<Node> getAgents() {
        return singletonList(agent);
    }

    @Override
    public Optional<Node> getObject() {
        return Optional.of(object);
    }

    @Override
    public Collection<Node> getTypes() {
        return activityTypes;
    }

    @Override
    public Collection<Node> getObjectTypes() {
        return objectTypes;
    }

    @Override
    public Optional<String> getObjectState() {
        return Optional.ofNullable(objectState);
    }

    @Override
    public Instant getCreated() {
        return created;
    }
}

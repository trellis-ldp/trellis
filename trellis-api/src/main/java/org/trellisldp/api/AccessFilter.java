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
package org.trellisldp.api;

import java.util.Set;

import org.apache.jena.graph.Node;

/**
 * A filter for access grants. A grant matches if it has one permission with all of these values.
 *
 * <p>Targets are compared as they are written in the grant: a collection does not match a resource inside it.
 *
 * @param assignee the agent, or null for any agent
 * @param targets the targets that the permission must have
 * @param actions the actions that the permission must have
 */
public record AccessFilter(Node assignee, Set<AccessTarget> targets, Set<AccessAction> actions) {

    /** A filter that matches every grant. */
    public static final AccessFilter ALL = new AccessFilter(null, Set.of(), Set.of());

    /**
     * Create a filter.
     *
     * @throws NullPointerException if the targets or the actions are null
     */
    public AccessFilter {
        targets = Set.copyOf(targets);
        actions = Set.copyOf(actions);
    }
}

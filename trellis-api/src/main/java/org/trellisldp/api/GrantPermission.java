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

import static java.util.Objects.requireNonNull;

import java.util.Set;

import org.apache.jena.graph.Node;

/**
 * A permission in an access request or grant, with the agent and the resources that it applies to.
 *
 * @param assignee the agent, or {@code foaf:Agent} for everyone
 * @param targets the resources
 * @param permission what the agent can do with each of the resources
 */
public record GrantPermission(Node assignee, Set<AccessTarget> targets, AccessPermission permission) {

    /**
     * Create a permission.
     *
     * @throws NullPointerException if any value is null
     */
    public GrantPermission {
        requireNonNull(assignee, "Assignee may not be null!");
        requireNonNull(permission, "Permission may not be null!");
        targets = Set.copyOf(targets);
    }
}

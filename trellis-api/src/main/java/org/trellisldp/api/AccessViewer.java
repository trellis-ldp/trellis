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

import org.apache.jena.graph.Node;

/**
 * An agent who reads access grants without full access to the storage.
 *
 * <p>A grant is visible to this agent if it has a permission that names the agent, rather than everyone, and that the
 * client can use.
 *
 * @param agent the agent
 * @param client the identifier of the client application, or null if it is not known
 */
public record AccessViewer(Node agent, String client) {

    /**
     * Create a viewer.
     *
     * @throws NullPointerException if the agent is null
     */
    public AccessViewer {
        requireNonNull(agent, "Agent may not be null!");
    }
}

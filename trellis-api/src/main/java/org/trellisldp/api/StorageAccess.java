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
 * The agents and applications that can have full access to a storage.
 *
 * @param controllers the agents that control the storage
 * @param trustedApplications the client identifiers of the applications through which a controller has full access
 */
public record StorageAccess(Set<Node> controllers, Set<String> trustedApplications) {

    /** The value that trusts every application. */
    public static final String ANY_APPLICATION = "*";

    /**
     * Create the access settings of a storage.
     *
     * @throws NullPointerException if any value is null
     */
    public StorageAccess {
        controllers = Set.copyOf(controllers);
        trustedApplications = Set.copyOf(trustedApplications);
    }
}

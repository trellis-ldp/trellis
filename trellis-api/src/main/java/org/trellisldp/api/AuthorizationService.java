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

import org.apache.jena.graph.Node;

/**
 * Checks what an agent may do. Unlike an HTTP filter, this does not need a request, so background jobs can use it.
 */
public interface AuthorizationService {

    /**
     * Check whether an agent may delete a resource.
     *
     * <p>This only covers the resource itself, not the resources that it contains.
     *
     * @param identifier the identifier of the resource
     * @param session the session of the agent, in which a user of this server has an internal identifier
     * @return true if the agent may delete the resource
     */
    boolean canDelete(Node identifier, Session session);
}

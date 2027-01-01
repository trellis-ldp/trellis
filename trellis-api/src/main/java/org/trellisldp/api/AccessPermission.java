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

import java.util.List;
import java.util.Set;

/**
 * A permission from an active access grant, for a resource and an agent that it applies to.
 *
 * @param actions the actions that the permission allows
 * @param constraints the conditions for using the permission, all of which must be satisfied
 */
public record AccessPermission(Set<AccessAction> actions, List<AccessConstraint> constraints) {

    /**
     * Create a permission.
     *
     * @throws NullPointerException if any value is null
     */
    public AccessPermission {
        actions = Set.copyOf(actions);
        constraints = List.copyOf(constraints);
    }
}

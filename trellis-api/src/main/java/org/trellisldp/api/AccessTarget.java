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
 * Something that a permission in an access grant applies to.
 *
 * @param resource the identifier of the resource
 * @param collection true if the permission also applies to everything below the resource
 */
public record AccessTarget(Node resource, boolean collection) {

    /**
     * Create a target.
     *
     * @throws NullPointerException if the resource is null
     */
    public AccessTarget {
        requireNonNull(resource, "Resource may not be null!");
    }
}

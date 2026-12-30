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

import static java.util.Objects.requireNonNull;

import java.util.Optional;

/**
 * The parts of a URL path: a resource, and possibly one of its auxiliary resources.
 *
 * @param resource the path of the resource, without a leading slash
 * @param type what the path refers to
 * @param value the time of a version in epoch seconds, the cursor of a page or the name of an extension graph;
 *      empty for every other type
 */
public record LwsPath(String resource, Type type, Optional<String> value) {

    /** The things that a path can refer to. */
    public enum Type {
        /** The storage. The resource of this path is the root container of the storage. */
        STORAGE,
        /** The resource itself. */
        RESOURCE,
        /** The description of a resource. */
        DESCRIPTION,
        /** The linkset of a resource. */
        LINKSET,
        /** The list of the versions of a resource. */
        TIMEMAP,
        /** One version of a resource. */
        VERSION,
        /** One page of a container listing. */
        PAGE,
        /** A configured extension graph. */
        EXTENSION
    }

    /**
     * Create a path.
     *
     * @param resource the path of the resource, without a leading slash
     * @param type what the path refers to
     * @param value the version, cursor or extension name, if there is one
     */
    public LwsPath {
        requireNonNull(resource, "The resource may not be null!");
        requireNonNull(type, "The type may not be null!");
        requireNonNull(value, "The value may not be null!");
    }
}

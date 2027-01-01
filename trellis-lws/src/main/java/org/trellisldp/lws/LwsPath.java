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
 * The parts of a URL path: a storage, a resource in it, and possibly one of the auxiliary resources of that resource.
 *
 * @param storage the path of the storage, without a leading slash. This is empty for the only storage of a server
 * @param resource the path of the resource, without a leading slash
 * @param type what the path refers to
 * @param value the time of a version in epoch seconds, the cursor of a page, the name of an extension graph or the ID
 *      of an operation; empty for every other type
 */
public record LwsPath(String storage, String resource, Type type, Optional<String> value) {

    /** The things that a path can refer to. */
    public enum Type {
        /** The storage. The resource of this path is the root container of the storage. */
        STORAGE,
        /** The path of the storage without its trailing slash. The resource is the same as for the storage. */
        STORAGE_REDIRECT,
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
        EXTENSION,
        /** The status of a background operation. The resource of this path is the status itself. */
        OPERATION
    }

    /**
     * Create a path.
     *
     * @param storage the path of the storage, without a leading slash
     * @param resource the path of the resource, without a leading slash
     * @param type what the path refers to
     * @param value the version, cursor, extension name or operation ID, if there is one
     */
    public LwsPath {
        requireNonNull(storage, "The storage may not be null!");
        requireNonNull(resource, "The resource may not be null!");
        requireNonNull(type, "The type may not be null!");
        requireNonNull(value, "The value may not be null!");
    }
}

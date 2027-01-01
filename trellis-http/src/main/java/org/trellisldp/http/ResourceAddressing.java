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

import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;

/**
 * The URLs that a protocol uses for the parts of a resource, such as its access control list or its versions.
 *
 * <p>The HTTP code that all protocols share does not build these URLs or interpret them. Instead, each protocol
 * module implements this interface.
 */
public interface ResourceAddressing {

    /**
     * Check whether a request is for the access control list of a resource, and not for the resource itself.
     *
     * @param uriInfo the URI information of the request
     * @return true if the request is for an access control list; false otherwise
     */
    boolean isAclRequest(UriInfo uriInfo);

    /**
     * Check whether a request is for something that has its own access rules, so access control lists do not apply.
     *
     * @param uriInfo the URI information of the request
     * @return true if the code that handles the request checks the access itself; false otherwise
     */
    default boolean hasOwnAccessRules(final UriInfo uriInfo) {
        return false;
    }

    /**
     * Get the URL of the access control list of a resource.
     *
     * @param path the absolute URL path of the resource, starting with a slash
     * @return the URL, or empty if the protocol does not have resources for access control lists
     */
    Optional<URI> getAclUrl(String path);

    /**
     * Get the URL of the TimeMap of a resource.
     *
     * @param identifier the URL of the resource
     * @return the URL of the TimeMap
     */
    String getTimemapUrl(String identifier);

    /**
     * Get the URL of one version of a resource.
     *
     * @param identifier the URL of the resource
     * @param time the time of the version
     * @return the URL of the version
     */
    String getVersionUrl(String identifier, Instant time);
}

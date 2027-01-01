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
package org.trellisldp.access;

import static jakarta.ws.rs.HttpMethod.DELETE;
import static jakarta.ws.rs.HttpMethod.GET;
import static jakarta.ws.rs.HttpMethod.HEAD;
import static jakarta.ws.rs.HttpMethod.OPTIONS;
import static jakarta.ws.rs.HttpMethod.PATCH;
import static jakarta.ws.rs.HttpMethod.POST;
import static jakarta.ws.rs.HttpMethod.PUT;
import static org.trellisldp.http.Prefer.PREFER_REPRESENTATION;
import static org.trellisldp.vocabulary.Trellis.PreferAudit;

import java.util.Set;

import org.trellisldp.api.AccessAction;
import org.trellisldp.http.Prefer;

/**
 * The access that a request needs.
 *
 * @param actions the actions that grants must allow, or an empty set if no grant is enough and the request needs full
 *     access
 */
public record RequiredAccess(Set<AccessAction> actions) {

    private static final RequiredAccess FULL = new RequiredAccess(Set.of());

    /**
     * Create the required access.
     *
     * @throws NullPointerException if the actions are null
     */
    public RequiredAccess {
        actions = Set.copyOf(actions);
    }

    /**
     * Get the access that a request needs.
     *
     * @param method the HTTP method
     * @param prefer the preferences of the client, may be null
     * @param auxiliary whether the request is for something that belongs to a resource, such as its description
     * @return the required access to the resource
     */
    public static RequiredAccess from(final String method, final Prefer prefer, final boolean auxiliary) {
        if (prefer != null && prefer.getInclude().contains(PreferAudit.getURI())) {
            return FULL;
        }
        return switch (method) {
            case GET, HEAD, OPTIONS -> new RequiredAccess(Set.of(AccessAction.READ));
            case PUT, PATCH -> modify(prefer);
            case POST -> new RequiredAccess(Set.of(auxiliary ? AccessAction.MODIFY : AccessAction.CREATE));
            case DELETE -> new RequiredAccess(Set.of(auxiliary ? AccessAction.MODIFY : AccessAction.DELETE));
            // No grant covers a method that the profile does not mention
            default -> FULL;
        };
    }

    /**
     * Check whether the request needs full access.
     *
     * @return true if grants are not enough; false otherwise
     */
    public boolean isFull() {
        return actions.isEmpty();
    }

    private static RequiredAccess modify(final Prefer prefer) {
        // The response shows the resource
        if (prefer != null && prefer.getPreference().filter(PREFER_REPRESENTATION::equals).isPresent()) {
            return new RequiredAccess(Set.of(AccessAction.MODIFY, AccessAction.READ));
        }
        return new RequiredAccess(Set.of(AccessAction.MODIFY));
    }
}

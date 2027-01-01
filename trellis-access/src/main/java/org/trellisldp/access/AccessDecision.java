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

import jakarta.ws.rs.core.Link;

import java.net.URI;
import java.util.List;
import java.util.Set;

/**
 * Whether a request is allowed.
 *
 * @param allowed whether the request is allowed
 * @param purposes the purposes for which the agent may use the response, or an empty set if there is no limit
 */
public record AccessDecision(boolean allowed, Set<URI> purposes) {

    /** The link relation for the purpose of a permission. */
    public static final String PURPOSE_RELATION = "http://www.w3.org/ns/odrl/2/purpose";

    static final AccessDecision ALLOWED = new AccessDecision(true, Set.of());
    static final AccessDecision REFUSED = new AccessDecision(false, Set.of());

    /**
     * Create a decision.
     *
     * @throws NullPointerException if the purposes are null
     */
    public AccessDecision {
        purposes = Set.copyOf(purposes);
    }

    /**
     * Get the links that tell the agent about the purposes.
     *
     * @return the links, in the order of their URIs
     */
    public List<Link> getPurposeLinks() {
        return purposes.stream().sorted().map(uri -> Link.fromUri(uri).rel(PURPOSE_RELATION).build()).toList();
    }
}

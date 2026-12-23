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

import static java.time.Instant.now;
import static java.util.Optional.ofNullable;
import static java.util.UUID.randomUUID;
import static org.trellisldp.api.TrellisUtils.TRELLIS_SESSION_PREFIX;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.vocabulary.Trellis.AnonymousAgent;

import jakarta.ws.rs.core.SecurityContext;

import java.time.Instant;
import java.util.Optional;

import org.apache.jena.graph.Node;
import org.trellisldp.api.Session;
import org.trellisldp.vocabulary.Trellis;

/**
 * @author acoburn
 */
public class HttpSession implements Session {

    private final Node identifier = createIRI(TRELLIS_SESSION_PREFIX + randomUUID());
    private final Node agent;
    private final Node delegatedBy;
    private final Instant created;

    /**
     * Create an HTTP-based session.
     *
     * @param agent the agent
     * @param delegatedBy the delegatedBy value
     */
    public HttpSession(final Node agent, final Node delegatedBy) {
        this.agent = agent;
        this.delegatedBy = delegatedBy;
        this.created = now();
    }

    /**
     * Create an HTTP-based session.
     *
     * @param agent the agent
     */
    public HttpSession(final Node agent) {
        this(agent, null);
    }

    /**
     * Create an HTTP-based session.
     */
    public HttpSession() {
        this(AnonymousAgent);
    }

    @Override
    public Node getIdentifier() {
        return identifier;
    }

    @Override
    public Node getAgent() {
        return agent;
    }

    @Override
    public Optional<Node> getDelegatedBy() {
        return ofNullable(delegatedBy);
    }

    @Override
    public Instant getCreated() {
        return created;
    }

    /**
     * Create a session from a security context.
     * @param security the security context
     * @return the session
     */
    public static Session from(final SecurityContext security) {
        if (security != null && security.getUserPrincipal() != null && security.getUserPrincipal().getName() != null) {
            final Node webid = createIRI(security.getUserPrincipal().getName());
            if (security.isUserInRole(TrellisRoles.ADMIN)) {
                return new HttpSession(Trellis.AdministratorAgent, webid);
            }
            return new HttpSession(webid);
        }
        return new HttpSession();

    }
}

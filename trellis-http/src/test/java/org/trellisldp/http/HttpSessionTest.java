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
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.TrellisUtils.TRELLIS_SESSION_PREFIX;

import jakarta.ws.rs.core.SecurityContext;

import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.trellisldp.api.Session;
import org.trellisldp.vocabulary.Trellis;

/**
 * @author acoburn
 */
class HttpSessionTest {

    @Test
    void testHttpSession() {
        final Instant time = now();
        final Session session = new HttpSession();
        assertEquals(Trellis.AnonymousAgent, session.getAgent(), "Incorrect agent in default session!");
        assertFalse(session.getDelegatedBy().isPresent(), "Unexpected delegatedBy property!");
        assertTrue(session.getIdentifier().getURI().startsWith(TRELLIS_SESSION_PREFIX), "ID has wrong prefix!");
        final Session session2 = new HttpSession();
        assertNotEquals(session.getIdentifier(), session2.getIdentifier(), "Session identifiers aren't unique!");
        assertFalse(session.getCreated().isBefore(time), "Session date precedes its creation!");
        assertFalse(session.getCreated().isAfter(session2.getCreated()), "Session date is out of order!");
    }

    @Test
    void testAdminHttpSession() {
        final String agent = "http://example.com/agent";
        final SecurityContext mockSecurityContext = mock(SecurityContext.class);
        final Principal mockPrincipal = mock(Principal.class);

        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockPrincipal.getName()).thenReturn(agent);
        when(mockSecurityContext.isUserInRole(TrellisRoles.ADMIN)).thenReturn(true);

        final Session session = HttpSession.from(mockSecurityContext);
        assertEquals(Trellis.AdministratorAgent, session.getAgent(), "Incorrect agent in admin session");
        assertEquals(of(createURI(agent)), session.getDelegatedBy(), "Incorrect delegate");
    }

    @Test
    void testNormalHttpSession() {
        final String agent = "http://example.com/agent";
        final SecurityContext mockSecurityContext = mock(SecurityContext.class);
        final Principal mockPrincipal = mock(Principal.class);

        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockPrincipal.getName()).thenReturn(agent);
        when(mockSecurityContext.isUserInRole(TrellisRoles.ADMIN)).thenReturn(false);

        final Session session = HttpSession.from(mockSecurityContext);
        assertEquals(createURI(agent), session.getAgent(), "Incorrect agent in admin session");
        assertFalse(session.getDelegatedBy().isPresent(), "Incorrect delegate");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testClientIdentifier(final boolean admin) {
        final String client = "https://app.example/id";
        final Session session = HttpSession.from(createSecurityContext("http://example.com/agent", client, admin));
        assertEquals(of(client), session.getClientIdentifier(), "Incorrect client");
        assertEquals(admin, session.getDelegatedBy().isPresent(), "Incorrect delegate");
    }

    @ParameterizedTest
    @MethodSource
    void testNoClientIdentifier(final Object claim) {
        final Session session = HttpSession.from(createSecurityContext("http://example.com/agent", claim, false));
        assertEquals(Optional.empty(), session.getClientIdentifier(), "Unexpected client");
    }

    static Stream<Object> testNoClientIdentifier() {
        return Stream.of(null, "", " ", 42L, List.of("https://app.example/id"));
    }

    @Test
    void testClientIdentifierWithoutAgent() {
        final Session session = HttpSession.from(createSecurityContext(null, "https://app.example/id", false));
        assertEquals(Trellis.AnonymousAgent, session.getAgent(), "Incorrect agent");
        assertEquals(Optional.empty(), session.getClientIdentifier(), "Unexpected client");
    }

    @Test
    void testNullPrincipalNameHttpSession() {
        final SecurityContext mockSecurityContext = mock(SecurityContext.class);
        final Principal mockPrincipal = mock(Principal.class);

        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(TrellisRoles.ADMIN)).thenReturn(false);

        final Session session = HttpSession.from(mockSecurityContext);
        assertEquals(Trellis.AnonymousAgent, session.getAgent(), "Incorrect agent");
        assertFalse(session.getDelegatedBy().isPresent(), "Incorrect delegate");
    }

    @Test
    void testNullPrincipalHttpSession() {
        final SecurityContext mockSecurityContext = mock(SecurityContext.class);

        final Session session = HttpSession.from(mockSecurityContext);
        assertEquals(Trellis.AnonymousAgent, session.getAgent(), "Incorrect agent");
        assertFalse(session.getDelegatedBy().isPresent(), "Incorrect delegate");
    }

    @Test
    void testNullSecurityContext() {
        final Session session = HttpSession.from(null);
        assertEquals(Trellis.AnonymousAgent, session.getAgent(), "Incorrect agent");
        assertFalse(session.getDelegatedBy().isPresent(), "Incorrect delegate");
    }

    private static SecurityContext createSecurityContext(final String agent, final Object client,
            final boolean admin) {
        final SecurityContext mockSecurityContext = mock(SecurityContext.class);
        final JsonWebToken mockToken = mock(JsonWebToken.class);

        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockToken);
        when(mockSecurityContext.isUserInRole(TrellisRoles.ADMIN)).thenReturn(admin);
        when(mockToken.getName()).thenReturn(agent);
        when(mockToken.getClaim("client_id")).thenReturn(client);
        return mockSecurityContext;
    }
}

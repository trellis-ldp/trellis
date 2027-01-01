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
package org.trellisldp.quarkus;

import static java.util.Collections.emptySet;
import static java.util.Collections.singleton;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.smallrye.jwt.auth.principal.DefaultJWTCallerPrincipal;

import jakarta.ws.rs.core.SecurityContext;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jose4j.jwt.JwtClaims;
import org.junit.jupiter.api.Test;
import org.trellisldp.http.HttpSession;
import org.trellisldp.http.TrellisRoles;

class WebIdSecurityContextTest {

    @Test
    void testNullPrincipal() {
        final SecurityContext ctx = new WebIdSecurityContext(null, null, emptySet());
        assertNull(ctx.getUserPrincipal());
    }

    @Test
    void testTokenWithoutWebIdOrGroups() {
        // e.g. the empty token injected for anonymous requests
        final JsonWebToken token = mock(JsonWebToken.class);
        final SecurityContext ctx = new WebIdSecurityContext(mock(SecurityContext.class), token,
                Set.of("https://example.com/admin"));
        assertNull(ctx.getUserPrincipal().getName());
        assertFalse(ctx.isUserInRole(TrellisRoles.ADMIN));
        assertTrue(ctx.isUserInRole(TrellisRoles.USER));
        assertFalse(ctx.isUserInRole("other-role"));
    }

    @Test
    void testClientIdentifier() {
        final String client = "https://app.example/id";
        assertEquals(Optional.of(client), getClientIdentifier(client));
        assertEquals(Optional.empty(), getClientIdentifier(List.of(client)));
        assertEquals(Optional.empty(), getClientIdentifier(null));
    }

    @Test
    void testMockedDelegate() {
        final SecurityContext mockDelegate = mock(SecurityContext.class);
        when(mockDelegate.isSecure()).thenReturn(true);
        when(mockDelegate.getAuthenticationScheme()).thenReturn("Bearer");

        final SecurityContext ctx = new WebIdSecurityContext(mockDelegate, null, emptySet());
        assertTrue(ctx.isSecure());
        assertEquals("Bearer", ctx.getAuthenticationScheme());
        assertFalse(ctx.isUserInRole(TrellisRoles.ADMIN));
        assertFalse(ctx.isUserInRole(TrellisRoles.USER));
        assertFalse(ctx.isUserInRole("other-role"));
    }

    @Test
    void testUserRoles() {
        final SecurityContext mockDelegate = mock(SecurityContext.class);
        final String sub = "https://example.com/users/acoburn";
        final JwtClaims claims = new JwtClaims();
        claims.setSubject(sub);
        final JsonWebToken principal = new DefaultJWTCallerPrincipal(claims);

        final SecurityContext ctx = new WebIdSecurityContext(mockDelegate, principal, emptySet());
        assertFalse(ctx.isUserInRole(TrellisRoles.ADMIN));
        assertTrue(ctx.isUserInRole(TrellisRoles.USER));
        assertFalse(ctx.isUserInRole("other-role"));
    }

    @Test
    void testAdminRoles() {
        final SecurityContext mockDelegate = mock(SecurityContext.class);
        final String sub = "https://example.com/users/acoburn";
        final JwtClaims claims = new JwtClaims();
        claims.setSubject(sub);
        claims.setClaim("groups", List.of("testers"));
        final JsonWebToken principal = new DefaultJWTCallerPrincipal(claims);

        final SecurityContext ctx = new WebIdSecurityContext(mockDelegate, principal, singleton(sub));
        assertTrue(ctx.isUserInRole(TrellisRoles.ADMIN));
        assertTrue(ctx.isUserInRole(TrellisRoles.USER));
        assertFalse(ctx.isUserInRole("other-role"));
        assertTrue(ctx.isUserInRole("testers"));
    }

    private static Optional<String> getClientIdentifier(final Object client) {
        final JwtClaims claims = new JwtClaims();
        claims.setSubject("https://example.com/users/acoburn");
        if (client != null) {
            claims.setClaim("client_id", client);
        }
        final SecurityContext ctx = new WebIdSecurityContext(mock(SecurityContext.class),
                new DefaultJWTCallerPrincipal(claims), emptySet());
        return HttpSession.from(ctx).getClientIdentifier();
    }
}

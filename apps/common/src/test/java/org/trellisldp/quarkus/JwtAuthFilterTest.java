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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.smallrye.jwt.auth.principal.DefaultJWTCallerPrincipal;

import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.SecurityContext;

import java.util.List;

import org.eclipse.microprofile.jwt.Claims;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jose4j.jwt.JwtClaims;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/**
 * @author acoburn
 */
class JwtAuthFilterTest {

    private final ArgumentCaptor<SecurityContext> securityArgument = ArgumentCaptor.captor();

    private final JwtAuthFilter filter = new JwtAuthFilter();

    @Test
    void testJwtAuthFilter() {
        final ContainerRequestContext mockContext = mock(ContainerRequestContext.class);
        final String agent = "https://people.apache.org/~acoburn/#i";

        filter.jwt = createToken(agent);
        assertDoesNotThrow(() -> filter.filter(mockContext));
        verify(mockContext).setSecurityContext(securityArgument.capture());
        assertEquals(agent, securityArgument.getValue().getUserPrincipal().getName());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"acoburn", "auth0|acoburn", "/acoburn", ""})
    void testJwtAuthInvalidSubject(final String subject) {
        final ContainerRequestContext mockContext = mock(ContainerRequestContext.class);

        filter.jwt = createToken(subject);
        final NotAuthorizedException ex = assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext));
        assertEquals(List.of("Bearer error=\"invalid_token\""), ex.getChallenges());
        verify(mockContext, never()).setSecurityContext(any());
    }

    @Test
    void testJwtAuthNoTokenFilter() {
        final ContainerRequestContext mockContext = mock(ContainerRequestContext.class);

        // The application injects an empty token
        filter.jwt = mock(JsonWebToken.class);
        assertDoesNotThrow(() -> filter.filter(mockContext));
        verify(mockContext).setSecurityContext(securityArgument.capture());
        assertNull(securityArgument.getValue().getUserPrincipal().getName());
    }

    private static DefaultJWTCallerPrincipal createToken(final String subject) {
        final JwtClaims claims = new JwtClaims();
        if (subject != null) {
            claims.setSubject(subject);
        }
        claims.setIssuer("https://example.com/idp/");
        // The server must ignore this claim
        claims.setClaim("webid", "https://example.com/profile#me");
        claims.setClaim(Claims.raw_token.name(), "abc");
        return new DefaultJWTCallerPrincipal(claims);
    }
}

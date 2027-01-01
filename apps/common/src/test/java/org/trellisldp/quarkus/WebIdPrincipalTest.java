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

import io.smallrye.jwt.auth.principal.DefaultJWTCallerPrincipal;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jose4j.jwt.JwtClaims;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class WebIdPrincipalTest {

    private static final String ISSUER = "https://example.com/idp/";

    @ParameterizedTest
    @ValueSource(strings = {"https://example.com/profile#me", "http://example.com/profile", "did:key:z6Mk",
        "urn:uuid:5d3f3c52-5b0e-4c39-8a0c-0c1ad7f7a1d5"})
    void testSubject(final String subject) {
        final JsonWebToken principal = createPrincipal(subject);
        assertEquals(subject, principal.getName());
        assertTrue(principal.getClaimNames().contains("sub"));
        assertEquals(ISSUER, principal.getIssuer());
        assertEquals(ISSUER, principal.getClaim("iss"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"acoburn", "auth0|acoburn", "//example.com/profile", "https://example.com/a b"})
    void testInvalidSubject(final String subject) {
        assertNull(createPrincipal(subject).getName());
    }

    private static JsonWebToken createPrincipal(final String subject) {
        final JwtClaims claims = new JwtClaims();
        if (subject != null) {
            claims.setSubject(subject);
        }
        claims.setIssuer(ISSUER);
        claims.setClaim("webid", "https://example.com/other#me");
        return new WebIdPrincipal(new DefaultJWTCallerPrincipal(claims));
    }
}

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
package org.trellisldp.quarkus.lws.database;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.jwt.build.JwtClaimsBuilder;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.test.TestAuthorizationServer;

@DisabledOnOs(value = WINDOWS, disabledReason = "Dev Services needs Linux containers")
@QuarkusTest
@WithTestResource(AccessTokenTest.AuthorizationServerResource.class)
class AccessTokenTest {

    /** An issuer with a path needs more settings. The tests of the other LWS application use one without a path. */
    private static final String ISSUER_PATH = "/realms/test";
    private static final String AGENT = "https://id.example/agent";
    private static final String ROOT = "/storage/";

    TestAuthorizationServer server;

    @Test
    void validToken() {
        assertStatus(200, server.sign(server.createClaims(AGENT)));
        given().when().get("/.well-known/oauth-protected-resource").then().assertThat()
            .statusCode(200).body("authorization_servers", contains(server.getIssuer()));
    }

    @Test
    void otherIssuer() {
        assertStatus(401, server.sign(server.createClaims(AGENT).issuer("https://as.example.com")));
    }

    @Test
    void expired() {
        assertStatus(401, server.sign(server.createClaims(AGENT).expiresAt(Instant.now().minusSeconds(60))));
    }

    @Test
    void noSubject() {
        final JwtClaimsBuilder claims = server.createClaims(AGENT);
        claims.remove("sub");
        assertStatus(401, server.sign(claims));
    }

    @Test
    void otherKey() throws Exception {
        // The introspection endpoint of the server says that these tokens are valid, but the application must not ask
        try (TestAuthorizationServer other = new TestAuthorizationServer("")) {
            assertStatus(401, other.sign(server.createClaims(AGENT)));
        }
        assertStatus(401, "opaque");
    }

    @Test
    void noToken() {
        given().when().get(ROOT).then().assertThat().statusCode(200);
    }

    private static void assertStatus(final int status, final String token) {
        given().auth().oauth2(token).when().get(ROOT).then().assertThat().statusCode(status);
    }

    /** Starts the authorization server before the application. */
    public static class AuthorizationServerResource implements QuarkusTestResourceLifecycleManager {

        private TestAuthorizationServer server;

        @Override
        public Map<String, String> start() {
            try {
                server = new TestAuthorizationServer(ISSUER_PATH);
            } catch (final IOException ex) {
                throw new IllegalStateException(ex);
            }
            return Map.of(
                "quarkus.oidc.auth-server-url", server.getUrl(),
                "quarkus.oidc.discovery-path", TestAuthorizationServer.METADATA_PATH + ISSUER_PATH,
                "quarkus.oidc.token.issuer", server.getIssuer(),
                // Quarkus only uses token introspection if there is a client identifier
                "quarkus.oidc.client-id", "trellis");
        }

        @Override
        public void stop() {
            if (server != null) {
                server.close();
            }
        }

        @Override
        public void inject(final Object testInstance) {
            ((AccessTokenTest) testInstance).server = server;
        }
    }
}

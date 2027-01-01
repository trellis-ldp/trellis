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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;
import static org.trellisldp.lws.LwsAddressing.Tenancy.MULTI;
import static org.trellisldp.lws.LwsAddressing.Tenancy.SINGLE;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;

import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.security.Principal;
import java.util.Map;
import java.util.Set;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AccessTokenAudienceFilterTest {

    private static final String SERVER = "http://localhost:8080/";
    private static final String TENANT = "5d3f3c52-5b0e-4c39-8a0c-0c1ad7f7a1d5";
    private static final String OTHER_TENANT = "0c2f6b0e-94a5-4be4-8a51-3c0f3a1f5c11";

    private final MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();

    @ParameterizedTest
    @ValueSource(strings = {"", "storage/", "storage/" + TENANT + "?a=b", "operations/" + TENANT})
    void singleStorage(final String path) {
        assertAccepted(SINGLE, SERVER, path, token(SERVER));
        assertAccepted(SINGLE, SERVER, path, token("https://other.example/", SERVER));
        assertRejected(SINGLE, SERVER, path, token("https://other.example/"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:8080", "http://localhost:8080/storage/", "HTTP://localhost:8080/"})
    void similarAudience(final String audience) {
        assertRejected(SINGLE, SERVER, "storage/", token(audience));
    }

    @Test
    void noAudience() {
        final JsonWebToken token = token();
        assertRejected(SINGLE, SERVER, "storage/", token);
        when(token.getAudience()).thenReturn(null);
        assertRejected(SINGLE, SERVER, "storage/", token);
    }

    @ParameterizedTest
    @ValueSource(strings = {TENANT, TENANT + "/", TENANT + "/storage/"})
    void multipleStorages(final String path) {
        assertAccepted(MULTI, SERVER, path, token(SERVER + TENANT + "/"));
        assertRejected(MULTI, SERVER, path, token(SERVER + OTHER_TENANT + "/"));
        assertRejected(MULTI, SERVER, path, token(SERVER));
    }

    @Test
    void baseUrl() {
        // The headers of a request do not change the audience
        headers.putSingle("Forwarded", "host=other.example;proto=https");
        assertAccepted(SINGLE, "https://example.com", "storage/", token("https://example.com/"));
        assertRejected(SINGLE, "https://example.com", "storage/", token("https://other.example/"));
        assertRejected(SINGLE, "https://example.com", "storage/", token(SERVER));
    }

    @Test
    void notInStorage() {
        assertAccepted(MULTI, SERVER, "other", token("https://other.example/"));
    }

    @Test
    void noToken() {
        assertAccepted(SINGLE, SERVER, "storage/", null);
        assertAccepted(SINGLE, SERVER, "storage/", mock(JsonWebToken.class));
    }

    @Test
    void otherPrincipal() {
        assertRejected(SINGLE, SERVER, "storage/", () -> "https://id.example/agent");
    }

    private void assertAccepted(final LwsAddressing.Tenancy tenancy, final String baseUrl, final String path,
            final Principal principal) {
        assertDoesNotThrow(() -> filter(tenancy, baseUrl, path, principal));
    }

    private void assertRejected(final LwsAddressing.Tenancy tenancy, final String baseUrl, final String path,
            final Principal principal) {
        assertThrows(NotAuthorizedException.class, () -> filter(tenancy, baseUrl, path, principal));
    }

    private void filter(final LwsAddressing.Tenancy tenancy, final String baseUrl, final String path,
            final Principal principal) {
        final AccessTokenAudienceFilter filter = new AccessTokenAudienceFilter(new SmallRyeConfigBuilder()
                .withSources(new PropertiesConfigSource(Map.of(CONFIG_HTTP_BASE_URL, baseUrl), "test")).build());
        filter.addressing = new LwsAddressing(tenancy, "storage", Map.of());

        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUri()).thenReturn(URI.create(SERVER));
        when(uriInfo.getRequestUri()).thenReturn(URI.create(SERVER + path));
        final SecurityContext security = mock(SecurityContext.class);
        when(security.getUserPrincipal()).thenReturn(principal);
        final ContainerRequestContext ctx = mock(ContainerRequestContext.class);
        when(ctx.getUriInfo()).thenReturn(uriInfo);
        when(ctx.getHeaders()).thenReturn(headers);
        when(ctx.getSecurityContext()).thenReturn(security);

        filter.filter(ctx);
    }

    private static JsonWebToken token(final String... audience) {
        final JsonWebToken token = mock(JsonWebToken.class);
        when(token.getRawToken()).thenReturn("abc");
        when(token.getAudience()).thenReturn(Set.of(audience));
        return token;
    }
}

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

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AuthenticationChallengeFilterTest {

    private static final String SERVER = "http://localhost:8080/";
    private static final String METADATA = ".well-known/oauth-protected-resource";
    private static final String TENANT = "5d3f3c52-5b0e-4c39-8a0c-0c1ad7f7a1d5";

    private final MultivaluedMap<String, String> requestHeaders = new MultivaluedHashMap<>();

    @ParameterizedTest
    @CsvSource({"storage/, /storage/", "'', ''", "?a=b, ?a=b", "storage/a%2Fb?q=%C3%A9, /storage/a%2Fb?q=%C3%A9"})
    void singleStorage(final String path, final String expected) {
        assertEquals(challenge(SERVER, SERVER + METADATA + expected), filter(SINGLE, "", path));
    }

    @ParameterizedTest
    @CsvSource({"https://example.com, https://example.com/, ''",
        "https://example.com/app, https://example.com/app/, /app",
        "https://example.com/app/, https://example.com/app/, /app"})
    void baseUrl(final String baseUrl, final String realm, final String path) {
        assertEquals(challenge(realm, "https://example.com/" + METADATA + path + "/storage/?a=b"),
                filter(SINGLE, baseUrl, "storage/?a=b"));
    }

    @Test
    void forwarded() {
        requestHeaders.putSingle("Forwarded", "host=example.com:8443;proto=https");
        assertEquals(challenge("https://example.com:8443/", "https://example.com:8443/" + METADATA + "/storage/"),
                filter(SINGLE, "", "storage/"));
    }

    @ParameterizedTest
    @ValueSource(strings = {TENANT, TENANT + "/", TENANT + "/storage/"})
    void multipleStorages(final String path) {
        assertEquals(challenge(SERVER + TENANT + "/", SERVER + METADATA + "/" + path),
                filter(MULTI, "", path));
    }

    @Test
    void notInStorage() {
        assertEquals("Bearer", filter(MULTI, "", "other"));
        requestHeaders.putSingle(HttpHeaders.AUTHORIZATION, "Bearer abc");
        assertEquals("Bearer error=\"invalid_token\"", filter(MULTI, "", "other"));
    }

    @ParameterizedTest
    @CsvSource({"Bearer abc, true", "bearer abc, true", "Basic abc, false", "Bearers abc, false", "Bearer, false"})
    void invalidToken(final String authorization, final boolean expected) {
        requestHeaders.putSingle(HttpHeaders.AUTHORIZATION, authorization);
        assertEquals(challenge(SERVER, SERVER + METADATA + "/storage/") + (expected ? ", error=\"invalid_token\"" : ""),
                filter(SINGLE, "", "storage/"));
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 403, 404})
    void otherStatus(final int status) {
        assertNull(filter(SINGLE, "", "storage/", status, new MultivaluedHashMap<>()));
    }

    private String filter(final LwsAddressing.Tenancy tenancy, final String baseUrl, final String path) {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        headers.addAll(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"trellis\"", "Basic");
        return filter(tenancy, baseUrl, path, 401, headers);
    }

    private String filter(final LwsAddressing.Tenancy tenancy, final String baseUrl,
            final String path, final int status, final MultivaluedMap<String, Object> headers) {
        final AuthenticationChallengeFilter filter = new AuthenticationChallengeFilter(new SmallRyeConfigBuilder()
                .withSources(new PropertiesConfigSource(Map.of(CONFIG_HTTP_BASE_URL, baseUrl), "test")).build());
        filter.addressing = new LwsAddressing(tenancy, "storage", Map.of());

        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUri()).thenReturn(URI.create(SERVER));
        when(uriInfo.getRequestUri()).thenReturn(URI.create(SERVER + path));
        final ContainerRequestContext req = mock(ContainerRequestContext.class);
        when(req.getUriInfo()).thenReturn(uriInfo);
        when(req.getHeaders()).thenReturn(requestHeaders);
        when(req.getHeaderString(HttpHeaders.AUTHORIZATION))
            .thenReturn(requestHeaders.getFirst(HttpHeaders.AUTHORIZATION));
        final ContainerResponseContext res = mock(ContainerResponseContext.class);
        when(res.getStatus()).thenReturn(status);
        when(res.getHeaders()).thenReturn(headers);

        filter.filter(req, res);

        final List<Object> values = headers.get(HttpHeaders.WWW_AUTHENTICATE);
        if (values == null) {
            return null;
        }
        assertEquals(1, values.size());
        return values.get(0).toString();
    }

    private static String challenge(final String realm, final String metadata) {
        return "Bearer realm=\"" + realm + "\", resource_metadata=\"" + metadata + "\"";
    }
}

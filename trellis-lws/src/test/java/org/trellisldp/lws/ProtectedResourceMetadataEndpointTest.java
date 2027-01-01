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
import static org.trellisldp.lws.ProtectedResourceMetadataEndpoint.CONFIG_OIDC_TOKEN_ISSUER;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;

import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProtectedResourceMetadataEndpointTest {

    private static final String SERVER = "http://localhost:8080/";
    private static final String METADATA = ".well-known/oauth-protected-resource";
    private static final String ISSUER = "https://as.example.com";
    private static final String TENANT = "5d3f3c52-5b0e-4c39-8a0c-0c1ad7f7a1d5";

    @ParameterizedTest
    @ValueSource(strings = {"/", "/?a=b", "/storage/", "/storage/" + TENANT, "/storage/" + TENANT + "/linkset",
        "/storage/a%2Fb%20c?q=%C3%A9&r", "/other"})
    void singleStorage(final String path) {
        assertMetadata("http://localhost:8080" + path, get("storage", config(ISSUER, SERVER), path));
    }

    @ParameterizedTest
    @CsvSource({"'', /", "?a=b, /?a=b"})
    void noPath(final String path, final String expected) {
        assertMetadata("http://localhost:8080" + expected, get("storage", config(ISSUER, SERVER), path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://example.com", "https://example.com/"})
    void baseUrl(final String baseUrl) {
        assertMetadata("https://example.com/storage/", get("storage", config(ISSUER, baseUrl), "/storage/"));
    }

    @Test
    void baseUrlWithPath() {
        final Config config = config(ISSUER, "https://example.com/app");
        assertMetadata("https://example.com/app/storage/", get("storage", config, "/app/storage/"));
        assertThrows(NotFoundException.class, () -> get("storage", config, "/storage/"));
        assertThrows(NotFoundException.class, () -> get("storage", config, "/application/"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/" + TENANT, "/" + TENANT + "/", "/" + TENANT + "/storage/"})
    void multipleStorages(final String path) {
        assertMetadata("http://localhost:8080" + path, getMultiTenant(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "/storage/", "/other/storage/", "//" + TENANT + "/"})
    void notInStorage(final String path) {
        assertThrows(NotFoundException.class, () -> getMultiTenant(path));
    }

    @Test
    void otherPaths() {
        final ProtectedResourceMetadataEndpoint endpoint = endpoint(new LwsAddressing(SINGLE, "storage", Map.of()),
                config(ISSUER, SERVER));
        when(endpoint.uriInfo.getRequestUri()).thenReturn(URI.create(SERVER + METADATA + "s"),
                URI.create(SERVER + "%2Ewell-known/oauth-protected-resource/storage/"));
        assertThrows(NotFoundException.class, endpoint::getMetadata);
        assertThrows(NotFoundException.class, endpoint::getMetadata);
    }

    @Test
    void noServer() {
        final Config config = config("", SERVER);
        assertThrows(NotFoundException.class, () -> get("storage", config, "/storage/"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"as.example.com", "/as", "urn:example:as", "https:///as", "https://as.example.com?a=b",
        "https://as.example.com#a", "https://as.example.com/a b", "ftp://as.example.com", "any", " "})
    void invalidServer(final String issuer) {
        final Config config = config(issuer, SERVER);
        assertThrows(IllegalArgumentException.class, () -> new ProtectedResourceMetadataEndpoint(config));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "example.com", "/app", "https:///app", "https://example.com?a=b",
        "https://example.com#a", "https://example.com/a b", "ftp://example.com"})
    void invalidBaseUrl(final String baseUrl) {
        final Config config = config(ISSUER, baseUrl);
        final Exception ex = assertThrows(IllegalArgumentException.class,
                () -> new ProtectedResourceMetadataEndpoint(config));
        assertTrue(ex.getMessage().contains(CONFIG_HTTP_BASE_URL));
    }

    private static Response getMultiTenant(final String path) {
        return get(new LwsAddressing(MULTI, "storage", Map.of()), config(ISSUER, SERVER), path);
    }

    private static Response get(final String rootName, final Config config, final String path) {
        return get(new LwsAddressing(SINGLE, rootName, Map.of()), config, path);
    }

    private static Response get(final LwsAddressing addressing, final Config config, final String path) {
        final ProtectedResourceMetadataEndpoint endpoint = endpoint(addressing, config);
        when(endpoint.uriInfo.getRequestUri()).thenReturn(URI.create(SERVER + METADATA + path));
        return endpoint.getMetadata();
    }

    private static ProtectedResourceMetadataEndpoint endpoint(final LwsAddressing addressing, final Config config) {
        final ProtectedResourceMetadataEndpoint endpoint = new ProtectedResourceMetadataEndpoint(config);
        endpoint.addressing = addressing;
        endpoint.uriInfo = mock(UriInfo.class);
        when(endpoint.uriInfo.getBaseUri()).thenReturn(URI.create(SERVER));
        return endpoint;
    }

    private static Config config(final String issuer, final String baseUrl) {
        return new SmallRyeConfigBuilder().withSources(new PropertiesConfigSource(Map.of(
                        CONFIG_OIDC_TOKEN_ISSUER, issuer, CONFIG_HTTP_BASE_URL, baseUrl), "test")).build();
    }

    private static void assertMetadata(final String resource, final Response response) {
        assertEquals(200, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        assertEquals("{\"resource\":\"" + resource + "\",\"authorization_servers\":[\"" + ISSUER + "\"]}",
                read(response));
    }

    private static String read(final Response response) {
        return new String((byte[]) response.getEntity(), StandardCharsets.UTF_8);
    }
}

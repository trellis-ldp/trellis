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

import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_EXTENSION_GRAPHS;
import static org.trellisldp.lws.LwsAddressing.Tenancy.MULTI;
import static org.trellisldp.lws.LwsAddressing.Tenancy.SINGLE;

import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.apache.jena.graph.Node;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LwsAddressingTest {

    private static final String BASE = "https://example.com";
    private static final String ID = "0b8f3b1c-7a52-4c1e-9d3e-5f6a7b8c9d0e";
    private static final String CURSOR = "f47ac10b-58cc-4372-a567-0e02b2c3d479";
    private static final String ROOT = "storage/";
    private static final String RESOURCE = ROOT + ID;
    private static final Node AUDIT = createURI("https://example.com/audit");

    private final LwsAddressing addressing = new LwsAddressing(SINGLE, "storage", Map.of("audit", AUDIT));

    @ParameterizedTest
    @ValueSource(strings = {ROOT, RESOURCE})
    void testParseResource(final String resource) {
        assertParsed(resource, resource, LwsPath.Type.RESOURCE, null);
        assertParsed("/" + resource, resource, LwsPath.Type.RESOURCE, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/"})
    void testParseStorage(final String path) {
        assertParsed(path, ROOT, LwsPath.Type.STORAGE, null);
    }

    @Test
    void testRootName() {
        final LwsAddressing configured = new LwsAddressing(rootName("data"));
        assertEquals("data/", configured.getRootPath());
        assertEquals(BASE + "/data/", configured.getRootUrl(BASE));
        assertEquals(BASE + "/data/" + ID, configured.getResourceUrl(BASE, UUID.fromString(ID)));
        assertEquals(Optional.of(new LwsPath("", "data/", LwsPath.Type.STORAGE, Optional.empty())),
                configured.parse("/"));
        assertEquals(Optional.of(new LwsPath("", "data/", LwsPath.Type.RESOURCE, Optional.empty())),
                configured.parse("/data/"));
        assertEquals(Optional.of(new LwsPath("", "data/" + ID, LwsPath.Type.LINKSET, Optional.empty())),
                configured.parse("/data/" + ID + "/linkset"));
        assertEquals(Optional.empty(), configured.parse("/" + ROOT));
        assertEquals(createURI("trellis:data/data/"), configured.toLwsIdentifier(createURI("trellis:data/data")));
        assertEquals(createURI("trellis:data/data/" + ID),
                configured.toLwsIdentifier(createURI("trellis:data/data/" + ID + "/")));
    }

    @Test
    void testDefaultRootName() {
        assertEquals(ROOT, new LwsAddressing().getRootPath());
        assertFalse(new LwsAddressing().isMultiTenant());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a/b", "/data", "data/", "a b", "%61", "é", ".", "..", ".well-known", "operations"})
    void testInvalidRootNames(final String name) {
        final Config config = rootName(name);
        final var ex = assertThrows(IllegalArgumentException.class, () -> new LwsAddressing(config));
        assertTrue(ex.getMessage().contains("trellis.lws.root-name"), ex.getMessage());
    }

    @Test
    void testMultiTenant() {
        final LwsAddressing multi = new LwsAddressing(MULTI, "storage", Map.of("audit", AUDIT));
        final String tenant = CURSOR + "/";
        assertTrue(multi.isMultiTenant());
        assertEquals(Optional.of(new LwsPath(tenant, tenant + ROOT, LwsPath.Type.STORAGE, Optional.empty())),
                multi.parse("/" + tenant));
        assertEquals(Optional.of(new LwsPath(tenant, tenant + ROOT, LwsPath.Type.STORAGE_REDIRECT, Optional.empty())),
                multi.parse("/" + CURSOR));
        assertEquals(Optional.of(new LwsPath(tenant, tenant + ROOT, LwsPath.Type.RESOURCE, Optional.empty())),
                multi.parse("/" + tenant + ROOT));
        assertEquals(Optional.of(new LwsPath(tenant, tenant + RESOURCE, LwsPath.Type.RESOURCE, Optional.empty())),
                multi.parse("/" + tenant + RESOURCE));
        assertEquals(Optional.of(new LwsPath(tenant, tenant + ROOT, LwsPath.Type.LINKSET, Optional.empty())),
                multi.parse("/" + tenant + ROOT + "linkset"));
        assertEquals(Optional.of(new LwsPath(tenant, tenant + RESOURCE, LwsPath.Type.VERSION, Optional.of("1"))),
                multi.parse("/" + tenant + RESOURCE + "/versions/1"));
        assertTrue(multi.isRoot(multi.parse(tenant + ROOT).orElseThrow()));
        assertFalse(multi.isRoot(multi.parse(tenant + RESOURCE).orElseThrow()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "//", ROOT, RESOURCE, "tenant", "tenant/", "tenant/" + ROOT, "/" + CURSOR + "//",
        CURSOR + "/storage", CURSOR + "/other/", CURSOR + "/" + ID, CURSOR + "/" + ID + "/" + ROOT,
        "F47AC10B-58CC-4372-A567-0E02B2C3D479/", "%66" + "47ac10b-58cc-4372-a567-0e02b2c3d479/"})
    void testMultiTenantUnknownPath(final String path) {
        assertEquals(Optional.empty(), new LwsAddressing(MULTI, "storage", Map.of()).parse(path));
    }

    @Test
    void testMultiTenantIdentifiers() {
        final LwsAddressing multi = new LwsAddressing(MULTI, "storage", Map.of());
        final String root = "trellis:data/" + CURSOR + "/storage";
        assertEquals(createURI(root + "/"), multi.toLwsIdentifier(createURI(root)));
        assertEquals(createURI(root + "/"), multi.toLwsIdentifier(createURI(root + "/")));
        assertEquals(createURI(root + "/" + ID), multi.toLwsIdentifier(createURI(root + "/" + ID + "/")));
        for (final String other : Set.of("trellis:data/storage", "trellis:data/", "https://example.com/storage")) {
            assertEquals(createURI(other), multi.toLwsIdentifier(createURI(other)));
        }
    }

    @ParameterizedTest
    @CsvSource({"single, false", "multi, true"})
    void testTenancy(final String value, final boolean expected) {
        assertEquals(expected, new LwsAddressing(tenancy(value)).isMultiTenant());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "MULTI", "many"})
    void testInvalidTenancy(final String value) {
        final Config config = tenancy(value);
        final var ex = assertThrows(IllegalArgumentException.class, () -> new LwsAddressing(config));
        assertTrue(ex.getMessage().contains("trellis.lws.tenancy"), ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOT, RESOURCE + "/"})
    void testParseAuxiliary(final String prefix) {
        final String resource = ROOT.equals(prefix) ? ROOT : RESOURCE;
        assertParsed(prefix + "description", resource, LwsPath.Type.DESCRIPTION, null);
        assertParsed(prefix + "linkset", resource, LwsPath.Type.LINKSET, null);
        assertParsed(prefix + "timemap", resource, LwsPath.Type.TIMEMAP, null);
        assertParsed(prefix + "versions/1496262729", resource, LwsPath.Type.VERSION, "1496262729");
        assertParsed(prefix + "pages/" + CURSOR, resource, LwsPath.Type.PAGE, CURSOR);
        assertParsed(prefix + "audit", resource, LwsPath.Type.EXTENSION, "audit");
    }

    @Test
    void testOperation() {
        final String path = "operations/" + ID;
        assertEquals(BASE + "/" + path, addressing.getOperationUrl(BASE + "/", UUID.fromString(ID)));
        assertParsed(path, path, LwsPath.Type.OPERATION, ID);
        final String tenant = CURSOR + "/";
        final LwsAddressing multi = new LwsAddressing(MULTI, "storage", Map.of());
        final LwsPath expected = new LwsPath(tenant, tenant + path, LwsPath.Type.OPERATION, Optional.of(ID));
        assertEquals(Optional.of(expected), multi.parse("/" + tenant + path));
        assertEquals(Optional.empty(), multi.parse(path));
        assertTrue(multi.isInStorage(createURI("trellis:data/" + tenant + RESOURCE), expected));
        assertFalse(multi.isInStorage(createURI("trellis:data/" + ID + "/" + RESOURCE), expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"operations", "operations/", "operations/1", "operations/" + ID + "/",
        "operations/" + ID + "/linkset", "/operations/" + ID, ROOT + "operations/" + ID, "%6Fperations/" + ID})
    void testUnknownOperation(final String path) {
        assertEquals(Optional.empty(), addressing.parse("/" + path));
    }

    @ParameterizedTest
    @CsvSource({"operations/" + ID + ", true", "%6Fperations/" + ID + ", false", "operations/" + ID + "/, false",
        "operations/../" + RESOURCE + ", false", RESOURCE + ", false", ROOT + ", false", "'', false"})
    void testOwnAccessRules(final String path, final boolean expected) {
        for (final String base : List.of("/", "/base/")) {
            final UriInfo uriInfo = mock(UriInfo.class);
            when(uriInfo.getBaseUri()).thenReturn(URI.create(BASE + base));
            when(uriInfo.getRequestUri()).thenReturn(URI.create(BASE + base + path));
            assertEquals(expected, addressing.hasOwnAccessRules(uriInfo));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"acl", "unknown", "", "description/", "linkset/foo", "audit/", "versions", "versions/",
        "versions/foo", "versions/-1", "versions/01", "versions/1496262729/", "versions/9999999999999", "pages",
        "pages/", "pages/2", "pages/" + CURSOR + "/", CURSOR, "a/b/c"})
    void testParseUnknownAuxiliary(final String name) {
        assertEquals(Optional.empty(), addressing.parse(RESOURCE + "/" + name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"//", "storage", "/storage", "//storage/", "storage//", "storage/acl", "storage/foo",
        "storage/versions", "storage/pages", "storage/0B8F3B1C-7A52-4C1E-9D3E-5F6A7B8C9D0E", "storage/1-1-1-1-1",
        "other/" + ID, ID, "storage/%61udit", "storage/a/" + ID})
    void testParseUnknownPath(final String path) {
        assertEquals(Optional.empty(), addressing.parse(path));
    }

    @Test
    void testResourceUrls() {
        assertEquals(BASE + "/storage/", addressing.getRootUrl(BASE));
        assertEquals(BASE + "/storage/", addressing.getRootUrl(BASE + "/"));
        assertEquals(BASE + "/storage/" + ID, addressing.getResourceUrl(BASE, UUID.fromString(ID)));
        assertEquals(BASE + "/storage/" + ID, addressing.getResourceUrl(BASE + "/", UUID.fromString(ID)));
    }

    @Test
    void testBuiltUrlsAreParsed() {
        final Instant time = Instant.ofEpochSecond(1496262729, 999_999_999);
        for (final String resource : Set.of(ROOT, RESOURCE)) {
            final String url = BASE + "/" + resource;
            final String prefix = url.endsWith("/") ? url : url + "/";
            assertUrl(prefix + "description", addressing.getDescriptionUrl(url), resource, LwsPath.Type.DESCRIPTION);
            assertUrl(prefix + "linkset", addressing.getLinksetUrl(url), resource, LwsPath.Type.LINKSET);
            assertUrl(prefix + "timemap", addressing.getTimemapUrl(url), resource, LwsPath.Type.TIMEMAP);
            assertUrl(prefix + "versions/1496262729", addressing.getVersionUrl(url, time), resource,
                    LwsPath.Type.VERSION);
            assertUrl(prefix + "pages/" + CURSOR, addressing.getPageUrl(url, UUID.fromString(CURSOR)), resource,
                    LwsPath.Type.PAGE);
            assertUrl(prefix + "audit", addressing.getExtensionUrl(url, "audit"), resource, LwsPath.Type.EXTENSION);
        }
    }

    @Test
    void testUnknownExtensionUrl() {
        assertThrows(IllegalArgumentException.class, () -> addressing.getExtensionUrl(BASE + "/storage/", "acl"));
    }

    @Test
    void testNoAclResources() {
        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getPath()).thenReturn(RESOURCE + "/acl");
        assertFalse(addressing.isAclRequest(uriInfo));
        assertEquals(Optional.empty(), addressing.getAclUrl("/" + RESOURCE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"acl", "description", "linkset", "pages", "timemap", "versions"})
    void testReservedExtensionNames(final String name) {
        final Config config = config("audit=https://example.com/audit," + name + "=https://example.com/graph");
        final var ex = assertThrows(IllegalArgumentException.class, () -> new LwsAddressing(config));
        assertTrue(ex.getMessage().contains("'" + name + "' is reserved"), ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {ID, "a/b", "a b", "%61", "é", ".", ".."})
    void testInvalidExtensionNames(final String name) {
        final Config config = config(name + "=https://example.com/graph");
        assertThrows(IllegalArgumentException.class, () -> new LwsAddressing(config));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://www.trellisldp.org/ns/trellis#PreferAccessControl",
        "http://www.trellisldp.org/ns/trellis#PreferAudit", "http://www.trellisldp.org/ns/trellis#PreferServerManaged",
        "http://www.trellisldp.org/ns/trellis#PreferUserManaged", "http://www.w3.org/ns/ldp#PreferContainment",
        "http://www.w3.org/ns/ldp#PreferMembership"})
    void testInternalExtensionGraphs(final String graph) {
        final Config config = config("foo=" + graph);
        final var ex = assertThrows(IllegalArgumentException.class, () -> new LwsAddressing(config));
        assertTrue(ex.getMessage().contains("'foo' is used by the server"), ex.getMessage());
    }

    @Test
    void testExtensionGraph() {
        assertEquals(Optional.of(AUDIT), addressing.getExtensionGraph("audit"));
        assertEquals(Optional.empty(), addressing.getExtensionGraph("acl"));
    }

    @Test
    void testExtensionsFromConfig() {
        final LwsAddressing configured = new LwsAddressing(config("foo=https://example.com/foo"));
        assertTrue(configured.parse(RESOURCE + "/foo").isPresent());
        assertTrue(configured.parse(RESOURCE + "/audit").isEmpty());
        assertTrue(new LwsAddressing().parse(RESOURCE + "/acl").isEmpty());
    }

    private void assertUrl(final String expected, final String url, final String resource, final LwsPath.Type type) {
        assertEquals(expected, url);
        final LwsPath path = addressing.parse(url.substring(BASE.length())).orElseThrow();
        assertEquals(resource, path.resource());
        assertEquals(type, path.type());
    }

    private void assertParsed(final String path, final String resource, final LwsPath.Type type, final String value) {
        assertEquals(Optional.of(new LwsPath("", resource, type, Optional.ofNullable(value))), addressing.parse(path));
    }

    private static Config config(final String extensions) {
        return config(CONFIG_HTTP_EXTENSION_GRAPHS, extensions);
    }

    private static Config rootName(final String name) {
        return config(LwsAddressing.CONFIG_LWS_ROOT_NAME, name);
    }

    private static Config tenancy(final String value) {
        return config(LwsAddressing.CONFIG_LWS_TENANCY, value);
    }

    private static Config config(final String key, final String value) {
        final Config config = mock(Config.class);
        when(config.getOptionalValue(key, String.class)).thenReturn(Optional.of(value));
        return config;
    }
}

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
package org.trellisldp.ldp;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.trellisldp.http.ResourceAddressing;

class LdpAddressingTest {

    private static final String URL = "http://example.com/resource";

    private final ResourceAddressing addressing = new LdpAddressing();

    @Test
    void testAclRequest() {
        assertFalse(addressing.isAclRequest(uriInfo()));
        assertFalse(addressing.isAclRequest(uriInfo("timemap")));
        assertTrue(addressing.isAclRequest(uriInfo("acl")));
        assertTrue(addressing.isAclRequest(uriInfo("foo", "acl")), "A repeated ext parameter hides the ACL request!");
    }

    @Test
    void testAclUrl() {
        assertEquals(Optional.of(URI.create("/resource?ext=acl")), addressing.getAclUrl("/resource"));
        assertEquals(Optional.of(URI.create("/?ext=acl")), addressing.getAclUrl("/"));
    }

    @Test
    void testMementoUrls() {
        assertEquals(URL + "?ext=timemap", addressing.getTimemapUrl(URL));
        assertEquals(URL + "?version=1496262729",
                addressing.getVersionUrl(URL, Instant.ofEpochSecond(1496262729, 999_999_999)));
    }

    private static UriInfo uriInfo(final String... ext) {
        final MultivaluedMap<String, String> params = new MultivaluedHashMap<>();
        params.addAll("ext", ext);
        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getQueryParameters()).thenReturn(params);
        return uriInfo;
    }
}

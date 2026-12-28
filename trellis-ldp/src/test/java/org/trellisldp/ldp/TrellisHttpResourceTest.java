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

import static jakarta.ws.rs.core.MediaType.WILDCARD_TYPE;
import static java.util.Collections.singletonMap;
import static java.util.stream.Stream.of;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.openMocks;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;

import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.apache.jena.sparql.core.DatasetGraph;
import org.glassfish.hk2.utilities.binding.AbstractBinder;
import org.glassfish.jersey.server.ResourceConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.CacheControlFilter;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.WebApplicationExceptionMapper;
import org.trellisldp.http.WebSubHeaderFilter;

/**
 * @author acoburn
 */
class TrellisHttpResourceTest extends AbstractTrellisHttpResourceTest {

    @Mock
    private LdpRequest mockLdpRequest;

    @Mock
    private HttpHeaders mockHttpHeaders;

    @Mock
    private Request mockRequest;

    @Mock
    private UriInfo mockUriInfo;

    @Override
    String getBaseUrl() {
        return getBaseUri().toString();
    }

    @Override
    protected Application configure() {

        openMocks(this);
        useFreePort();

        System.setProperty(WebSubHeaderFilter.CONFIG_HTTP_WEB_SUB_HUB, HUB);
        System.setProperty(CONFIG_HTTP_BASE_URL, getBaseUrl());

        final ResourceConfig config = new ResourceConfig();
        config.register(new WebApplicationExceptionMapper());
        config.register(new TrellisHttpResource());
        config.register(new CacheControlFilter());
        config.register(new TrellisHttpFilter());
        config.register(new WebSubHeaderFilter());
        config.register(new AbstractBinder() {
            @Override
            protected void configure() {
                bind(mockBundler).to(ServiceBundler.class);
            }
        });
        return config;
    }

    @Test
    void testNoBaseURL() throws URISyntaxException {
        final TrellisHttpResource matcher = new TrellisHttpResource();
        matcher.baseUrl = Optional.empty();
        matcher.services = mockBundler;
        matcher.request = mockRequest;
        matcher.uriInfo = mockUriInfo;
        matcher.headers = mockHttpHeaders;

        when(mockUriInfo.getPathParameters()).thenReturn(new MultivaluedHashMap<>(singletonMap("path", "resource")));
        when(mockUriInfo.getPath()).thenReturn("resource");
        when(mockUriInfo.getBaseUri()).thenReturn(new URI("http://my.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(new MultivaluedHashMap<>());
        when(mockHttpHeaders.getRequestHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockLdpRequest.getAcceptableMediaTypes()).thenReturn(List.of(WILDCARD_TYPE));

        try (final Response res = matcher.getResourceHeaders()) {
            assertTrue(getLinks(res).stream().anyMatch(l ->
                        l.getRel().equals("self") && l.getUri().toString().startsWith("http://my.example.com/")),
                    "Missing rel=self header with correct prefix!");
        }
    }

    @Test
    void testInitializeExistingLdpResourceWithFailure() {
        final ResourceService mockService = mock(ResourceService.class);
        when(mockBundler.getResourceService()).thenReturn(mockService);
        when(mockService.get(root)).thenThrow(new TrellisRuntimeException("Expected exception"));

        final TrellisHttpResource matcher = new TrellisHttpResource();
        matcher.services = mockBundler;
        assertDoesNotThrow(() -> matcher.initialize());
        assertAll("Verify interactions with init-errored resource service", verifyInteractions(mockService));
    }

    @Test
    void testInitializeExistingLdpResource() {
        final ResourceService mockService = mock(ResourceService.class);
        when(mockBundler.getResourceService()).thenReturn(mockService);
        when(mockService.get(root)).thenAnswer(inv -> mockRootResource);

        final TrellisHttpResource matcher = new TrellisHttpResource();
        matcher.services = mockBundler;
        matcher.initialize();
        assertAll("Verify interactions with resource service", verifyInteractions(mockService));
    }

    @Test
    void testInitializeoNoLdpResource() {
        final ResourceService mockService = mock(ResourceService.class);
        when(mockBundler.getResourceService()).thenReturn(mockService);
        when(mockService.get(root)).thenAnswer(inv -> MISSING_RESOURCE);

        final TrellisHttpResource matcher = new TrellisHttpResource();
        matcher.services = mockBundler;
        matcher.initialize();

        verify(mockService, description("Re-create a missing root resource on initialization"))
            .create(any(Metadata.class), any(DatasetGraph.class));
        verify(mockService, never().description("Don't try to replace a non-existent root on initialization"))
            .replace(any(Metadata.class), any(DatasetGraph.class));
        verify(mockService, description("Verify that the root resource is fetched only once")).get(root);
    }

    @Test
    void testInitializeoDeletedLdpResource() {
        final ResourceService mockService = mock(ResourceService.class);
        when(mockBundler.getResourceService()).thenReturn(mockService);
        when(mockService.get(root)).thenAnswer(inv -> DELETED_RESOURCE);

        final TrellisHttpResource matcher = new TrellisHttpResource();
        matcher.services = mockBundler;
        matcher.initialize();

        verify(mockService, description("A previously deleted root resource should be re-created upon initialization"))
            .create(any(Metadata.class), any(DatasetGraph.class));
        verify(mockService, never().description("replace shouldn't be called when re-initializing a deleted root"))
            .replace(any(Metadata.class), any(DatasetGraph.class));
        verify(mockService, description("Verify that the root resource is fetched only once")).get(root);
    }

    private Stream<Executable> verifyInteractions(final ResourceService svc) {
        return of(
                () -> verify(svc, never().description("Don't re-initialize the root if it already exists"))
                        .create(any(Metadata.class), any(DatasetGraph.class)),
                () -> verify(svc, never().description("Don't re-initialize the root if it already exists"))
                        .replace(any(Metadata.class), any(DatasetGraph.class)),
                () -> verify(svc, description("Verify that the root resource is fetched only once")).get(root));
    }
}

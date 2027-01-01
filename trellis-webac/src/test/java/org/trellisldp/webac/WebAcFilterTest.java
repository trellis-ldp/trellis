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
package org.trellisldp.webac;

import static jakarta.ws.rs.HttpMethod.DELETE;
import static jakarta.ws.rs.core.Response.Status.FORBIDDEN;
import static jakarta.ws.rs.core.Response.Status.OK;
import static java.net.URI.create;
import static java.util.Collections.*;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.http.HttpConstants.PREFER;

import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.jena.graph.Node;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.http.ResourceAddressing;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.Trellis;

/**
 * @author acoburn
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ExtendWith(MockitoExtension.class)
class WebAcFilterTest {

    private static final Set<Node> allModes = new HashSet<>();
    private static final ResourceAddressing ADDRESSING = new QueryAddressing();
    private static final String WEBID = "https://example.com/user#me";

    static {
        allModes.add(ACL.Append);
        allModes.add(ACL.Read);
        allModes.add(ACL.Write);
        allModes.add(ACL.Control);
    }

    private static final Node effectiveAcl = createURI(TRELLIS_DATA_PREFIX);

    @Mock
    private WebAcService mockWebAcService;

    @Mock
    private ResourceService mockResourceService;

    @Mock
    private ContainerRequestContext mockContext;

    @Mock
    private ContainerResponseContext mockResponseContext;

    @Mock
    private SecurityContext mockSecurityContext;

    @Mock
    private UriInfo mockUriInfo;

    @Mock
    private MultivaluedMap<String, String> mockQueryParams;

    @Mock
    private Principal mockPrincipal;

    @Captor
    private ArgumentCaptor<AuthorizedModes> modesArgument;

    @Test
    void testFilterUnknownMethod() {
        final Set<Node> modes = new HashSet<>(Set.of(ACL.Read, ACL.Append));
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockContext.getMethod()).thenReturn("FOO");
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "Unknown method allowed without Write access!");

        modes.add(ACL.Write);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Exception thrown with unknown method!");
    }

    @Test
    void testFilterOwnAccessRules() {
        final ResourceAddressing addressing = mock(ResourceAddressing.class);
        when(addressing.hasOwnAccessRules(mockUriInfo)).thenReturn(true);
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = addressing;
        assertDoesNotThrow(() -> filter.filter(mockContext));
        verifyNoInteractions(mockWebAcService);
        verify(mockContext, never()).setProperty(any(), any());
        assertFalse(ADDRESSING.hasOwnAccessRules(mockUriInfo));
    }

    @Test
    void testFilterRead() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockContext.getMethod()).thenReturn("GET");
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Read ability!");

        verify(mockContext).setProperty(eq(WebAcFilter.SESSION_WEBAC_MODES), modesArgument.capture());
        assertTrue(modesArgument.getValue().accessModes().contains(ACL.Read));
        assertEquals(modes.size(), modesArgument.getValue().accessModes().size());

        modes.clear();
        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");

    }

    @Test
    void testFilterReadSlashPath() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockContext.getMethod()).thenReturn("GET");
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockUriInfo.getPath()).thenReturn("container/");
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Read ability!");

        modes.clear();
        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterReadHead() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockContext.getMethod()).thenReturn("HEAD");
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Read ability!");

        modes.clear();
        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterWrite() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getMethod()).thenReturn("PUT");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Write);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Write ability!");

        modes.clear();
        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterWriteWithPreferRead() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");

        when(mockContext.getMethod()).thenReturn("PUT");
        when(mockContext.getHeaderString(PREFER)).thenReturn("return=representation");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Write);

        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Write ability!");
    }

    @Test
    void testFilterWriteWithPreferMinimal() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockContext.getMethod()).thenReturn("PUT");
        when(mockContext.getHeaderString(PREFER)).thenReturn("return=minimal");
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Write);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Write ability!");

        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Write ability!");
    }

    @Test
    void testFilterWritePatch() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getMethod()).thenReturn("PATCH");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Write);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Write ability!");

        modes.clear();
        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterAppend() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getMethod()).thenReturn("POST");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Append);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Append ability!");

        modes.add(ACL.Write);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Write ability!");

        modes.remove(ACL.Append);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after removing Append ability!");

        modes.clear();
        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterControl() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getMethod()).thenReturn("GET");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Read ability!");

        when(mockContext.getHeaderString("Prefer"))
            .thenReturn("return=representation; include=\"" + Trellis.PreferAudit.getURI() + "\"");

        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        modes.add(ACL.Control);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Control ability!");

        modes.clear();
        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterControl2() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getMethod()).thenReturn("GET");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Read ability!");

        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of("acl"));

        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No expception thrown when not authorized!");

        modes.add(ACL.Control);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Control ability!");

        modes.clear();
        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterControlWithPrefer() {
        final Set<Node> modes = new HashSet<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getMethod()).thenReturn("GET");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, modes));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        modes.add(ACL.Read);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Read ability!");

        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockContext.getHeaderString(PREFER))
            .thenReturn("return=representation; include=\"" + Trellis.PreferAudit.getURI() + "\"");
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No exception thrown when not authorized!");

        modes.add(ACL.Control);
        assertDoesNotThrow(() -> filter.filter(mockContext), "Unexpected exception after adding Control ability!");

        modes.clear();
        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        assertThrows(ForbiddenException.class, () -> filter.filter(mockContext),
                "No exception thrown!");
    }

    @Test
    void testFilterChallenges() {
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");

        when(mockContext.getMethod()).thenReturn("POST");
        when(mockWebAcService.getAuthorizedModes(any(Node.class), any(Session.class)))
            .thenReturn(new AuthorizedModes(effectiveAcl, emptySet()));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;
        filter.challenges = List.of("Foo realm=\"my-realm\" scope=\"my-scope\"",
                    "Bar realm=\"my-realm\" scope=\"my-scope\"");
        filter.baseUrl = "http://example.com/";

        final List<Object> challenges = assertThrows(NotAuthorizedException.class, () -> filter.filter(mockContext),
                "No auth exception thrown with no access modes!").getChallenges();

        assertTrue(challenges.contains("Foo realm=\"my-realm\" scope=\"my-scope\""), "Foo not among challenges!");
        assertTrue(challenges.contains("Bar realm=\"my-realm\" scope=\"my-scope\""), "Bar not among challenges!");
    }

    @Test
    void testFilterResponseNoSessionModes() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        when(mockResponseContext.getStatusInfo()).thenReturn(OK);

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertTrue(headers.isEmpty());
    }

    @Test
    void testFilterResponseNoAuthorizationModes() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new Object());

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertTrue(headers.isEmpty());
    }

    @Test
    void testFilterResponseNoControl() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(effectiveAcl, singleton(ACL.Read)));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertTrue(headers.isEmpty());
    }

    @Test
    void testFilterResponseWithControl() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        final MultivaluedMap<String, String> stringHeaders = new MultivaluedHashMap<>();
        stringHeaders.putSingle("Link", "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\"");
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");

        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockResponseContext.getHeaders()).thenReturn(headers);
        when(mockResponseContext.getStringHeaders()).thenReturn(stringHeaders);
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(effectiveAcl, allModes));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertFalse(headers.isEmpty());

        final List<Object> links = headers.get("Link");
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains("acl") && "/?ext=acl".equals(link.getUri().toString())));
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    "/?ext=acl".equals(link.getUri().toString()) &&
                    link.getRels().contains(Trellis.effectiveAcl.getURI())));
    }

    @Test
    void testFilterResponseWithControl2() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        final MultivaluedMap<String, String> stringHeaders = new MultivaluedHashMap<>();
        stringHeaders.putSingle("Link", "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"blah\"");
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");
        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockResponseContext.getHeaders()).thenReturn(headers);
        when(mockResponseContext.getStringHeaders()).thenReturn(stringHeaders);
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(effectiveAcl, allModes));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertFalse(headers.isEmpty());

        final List<Object> links = headers.get("Link");
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains("acl") && "/?ext=acl".equals(link.getUri().toString())));
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    "/?ext=acl".equals(link.getUri().toString()) &&
                    link.getRels().contains(Trellis.effectiveAcl.getURI())));
    }

    @Test
    void testFilterResourceResponseWithControl() {
        final Node localEffectiveAcl = createURI(TRELLIS_DATA_PREFIX + "resource");
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        final MultivaluedMap<String, String> stringHeaders = new MultivaluedHashMap<>();
        stringHeaders.putSingle("Link", "<http://www.w3.org/ns/ldp#RDFSource>; rel=\"type\"");
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");

        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockResponseContext.getHeaders()).thenReturn(headers);
        when(mockResponseContext.getStringHeaders()).thenReturn(stringHeaders);
        when(mockUriInfo.getPath()).thenReturn("/resource");

        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(localEffectiveAcl, allModes));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertFalse(headers.isEmpty());

        final List<Object> links = headers.get("Link");
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains("acl") && "/resource?ext=acl".equals(link.getUri().toString())));
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    "/resource?ext=acl".equals(link.getUri().toString()) &&
                    link.getRels().contains(Trellis.effectiveAcl.getURI())));
    }

    @Test
    void testFilterContainerResponseWithControl() {
        final Node localEffectiveAcl = createURI(TRELLIS_DATA_PREFIX + "container");
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        final MultivaluedMap<String, String> stringHeaders = new MultivaluedHashMap<>();
        stringHeaders.putSingle("Link", "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\"");
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockUriInfo.getPath()).thenReturn("/container/");
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockResponseContext.getHeaders()).thenReturn(headers);
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(localEffectiveAcl, allModes));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertFalse(headers.isEmpty());

        final List<Object> links = headers.get("Link");
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains("acl") && "/container/?ext=acl".equals(link.getUri().toString())));
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    "/container/?ext=acl".equals(link.getUri().toString()) &&
                    link.getRels().contains(Trellis.effectiveAcl.getURI())));
    }

    @Test
    void testFilterResponseDelete() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockContext.getMethod()).thenReturn(DELETE);
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(effectiveAcl, allModes));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertTrue(headers.isEmpty());
    }

    @Test
    void testFilterResponseBaseUrl() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        final MultivaluedMap<String, String> stringHeaders = new MultivaluedHashMap<>();
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockQueryParams.getOrDefault("ext", List.of())).thenReturn(List.of());
        when(mockUriInfo.getPath()).thenReturn("");

        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockResponseContext.getHeaders()).thenReturn(headers);
        when(mockUriInfo.getPath()).thenReturn("/path");
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(effectiveAcl, allModes));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertFalse(headers.isEmpty());

        final List<Object> links = headers.get("Link");
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains("acl") && "/path?ext=acl".equals(link.getUri().toString())));
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    "/?ext=acl".equals(link.getUri().toString()) &&
                    link.getRels().contains(Trellis.effectiveAcl.getURI())));
    }

    @Test
    void testFilterResponseWebac2() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        final MultivaluedMap<String, String> params = new MultivaluedHashMap<>();
        final MultivaluedMap<String, String> stringHeaders = new MultivaluedHashMap<>();
        params.add("ext", "foo");
        params.add("ext", "acl");
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockUriInfo.getQueryParameters()).thenReturn(mockQueryParams);
        when(mockUriInfo.getPath()).thenReturn("");

        when(mockResponseContext.getStatusInfo()).thenReturn(OK);
        when(mockResponseContext.getHeaders()).thenReturn(headers);
        when(mockUriInfo.getQueryParameters()).thenReturn(params);
        when(mockUriInfo.getPath()).thenReturn("path/");
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(effectiveAcl, allModes));

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);

        final List<Object> links = headers.get("Link");
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains("acl") && "/path/?ext=acl".equals(link.getUri().toString())));
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains("self") && "/path/?ext=acl".equals(link.getUri().toString())));
        assertTrue(links.stream().map(Link.class::cast).anyMatch(link ->
                    link.getRels().contains(Trellis.effectiveAcl.getURI()) &&
                    "/?ext=acl".equals(link.getUri().toString())));
    }

    @Test
    void testFilterResponseForbidden() {
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();

        when(mockResponseContext.getStatusInfo()).thenReturn(FORBIDDEN);

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = ADDRESSING;

        assertTrue(headers.isEmpty());
        filter.filter(mockContext, mockResponseContext);
        assertTrue(headers.isEmpty());
    }

    @Test
    void testNoParamCtor() {
        assertDoesNotThrow(() -> new WebAcFilter());
    }

    @Test
    void testSessionBuilder() {
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        final String baseUrl = "https://example.com/";
        final Session session = WebAcFilter.buildSession(mockContext, baseUrl);
        assertEquals("trellis:data/user#me", session.getAgent().getURI());
    }

    @Test
    void testSessionBuilderNoSlash() {
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);

        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        final String baseUrl = "https://example.com";
        final Session session = WebAcFilter.buildSession(mockContext, baseUrl);
        assertEquals("trellis:data/user#me", session.getAgent().getURI());
    }

    @Test
    void testSessionBuilderClientIdentifier() {
        final String client = "https://app.example/id";
        final JsonWebToken mockToken = mock(JsonWebToken.class);
        when(mockToken.getName()).thenReturn(WEBID);
        when(mockToken.getClaim("client_id")).thenReturn(client);
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockToken);
        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);

        final Session session = WebAcFilter.buildSession(mockContext, "https://example.com/");
        assertEquals("trellis:data/user#me", session.getAgent().getURI());
        assertEquals(Optional.of(client), session.getClientIdentifier());
    }

    @Test
    void testSessionBuilderNoBaseUrl() {
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        when(mockUriInfo.getBaseUri()).thenReturn(create("https://data.example.com/"));
        when(mockSecurityContext.getUserPrincipal()).thenReturn(mockPrincipal);
        when(mockSecurityContext.isUserInRole(anyString())).thenReturn(false);
        when(mockPrincipal.getName()).thenReturn(WEBID);
        when(mockContext.getSecurityContext()).thenReturn(mockSecurityContext);
        final Session session = WebAcFilter.buildSession(mockContext, null);
        assertEquals(WEBID, session.getAgent().getURI());
    }

    @Test
    void testWebAcChecksCanBeDisabled() {
        final Set<Node> modes = new HashSet<>();

        try {
            System.setProperty(WebAcFilter.CONFIG_WEBAC_ENABED, "false");
            final WebAcFilter filter = new WebAcFilter();
            filter.accessService = mockWebAcService;
            filter.resourceService = mockResourceService;
            filter.addressing = ADDRESSING;

            assertDoesNotThrow(() -> filter.filter(mockContext),
                    "No exception thrown when WebAC is disabled!");
        } finally {
            System.clearProperty(WebAcFilter.CONFIG_WEBAC_ENABED);
        }
    }

    @Test
    void testBuildChallenge() {
        assertEquals("Bearer realm=\"trellis\" scope=\"webid\"",
                WebAcFilter.buildChallenge("Bearer", "trellis", "webid"));
        assertEquals("Bearer", WebAcFilter.buildChallenge("Bearer", "", ""));
    }

    @Test
    void testNoAclResources() {
        when(mockContext.getUriInfo()).thenReturn(mockUriInfo);
        when(mockContext.getMethod()).thenReturn("GET");
        when(mockUriInfo.getPath()).thenReturn("resource");
        when(mockContext.getProperty(WebAcFilter.SESSION_WEBAC_MODES))
            .thenReturn(new AuthorizedModes(effectiveAcl, allModes));
        final MultivaluedMap<String, Object> headers = new MultivaluedHashMap<>();
        lenient().when(mockResponseContext.getHeaders()).thenReturn(headers);
        when(mockResponseContext.getStatusInfo()).thenReturn(OK);

        final WebAcFilter filter = new WebAcFilter();
        filter.accessService = mockWebAcService;
        filter.resourceService = mockResourceService;
        filter.addressing = new NoAclAddressing();
        filter.filter(mockContext, mockResponseContext);
        assertTrue(headers.isEmpty(), "Unexpected link to an ACL resource!");
    }

    private static final class QueryAddressing implements ResourceAddressing {
        @Override
        public boolean isAclRequest(final UriInfo uriInfo) {
            return uriInfo.getQueryParameters().getOrDefault("ext", List.of()).contains("acl");
        }

        @Override
        public Optional<URI> getAclUrl(final String path) {
            return Optional.of(create(path + "?ext=acl"));
        }

        @Override
        public String getTimemapUrl(final String identifier) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String getVersionUrl(final String identifier, final Instant time) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class NoAclAddressing implements ResourceAddressing {
        @Override
        public boolean isAclRequest(final UriInfo uriInfo) {
            return false;
        }

        @Override
        public Optional<URI> getAclUrl(final String path) {
            return Optional.empty();
        }

        @Override
        public String getTimemapUrl(final String identifier) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String getVersionUrl(final String identifier, final Instant time) {
            throw new UnsupportedOperationException();
        }
    }
}

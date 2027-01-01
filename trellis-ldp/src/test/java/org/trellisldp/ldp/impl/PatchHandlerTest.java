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
package org.trellisldp.ldp.impl;

import static jakarta.ws.rs.core.Link.TYPE;
import static jakarta.ws.rs.core.Link.fromUri;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.CREATED;
import static jakarta.ws.rs.core.Response.Status.GONE;
import static jakarta.ws.rs.core.Response.Status.NOT_FOUND;
import static jakarta.ws.rs.core.Response.Status.NO_CONTENT;
import static jakarta.ws.rs.core.Response.Status.OK;
import static java.util.Collections.emptySet;
import static java.util.stream.Stream.of;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.Syntax.SPARQL_UPDATE;
import static org.trellisldp.http.HttpConstants.ACCEPT_POST;
import static org.trellisldp.http.HttpConstants.ACCEPT_RANGES;
import static org.trellisldp.http.HttpConstants.ACL;
import static org.trellisldp.http.HttpConstants.PREFERENCE_APPLIED;
import static org.trellisldp.http.RdfMediaType.APPLICATION_SPARQL_UPDATE;
import static org.trellisldp.http.RdfMediaType.TEXT_TURTLE_TYPE;
import static org.trellisldp.vocabulary.Trellis.PreferUserManaged;
import static org.trellisldp.vocabulary.Trellis.UnsupportedInteractionModel;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

import java.util.Optional;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Notification;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.DefaultAuditService;
import org.trellisldp.http.Prefer;
import org.trellisldp.vocabulary.LDP;

/**
 * @author acoburn
 */
class PatchHandlerTest extends BaseTestHandler {

    private static final String ERR_CONTENT_TYPE = "Incorrect content-type header!";
    private static final String RETURN_REPRESENTATION = "return=representation";

    private static final String INSERT = "INSERT { <> <http://purl.org/dc/terms/title> \"A title\" } WHERE {}";

    @Test
    void testPatchNoSparql() {
        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, null, mockBundler, extensions, false,
                null, null);
        try (final Response res = assertThrows(BadRequestException.class, () ->
                patchHandler.initialize(mockParent, mockResource),
                "No exception thrown with a null input!").getResponse()) {
            assertEquals(BAD_REQUEST, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testPatchMissing() {
        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, null, mockBundler, extensions, false,
                null, null);
        try (final Response res = assertThrows(NotFoundException.class, () ->
                    patchHandler.initialize(mockParent, MISSING_RESOURCE)).getResponse()) {
            assertEquals(NOT_FOUND, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testPatchGone() {
        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, null, mockBundler, extensions, false,
                null, null);
        try (final Response res = assertThrows(ClientErrorException.class, () ->
                    patchHandler.initialize(mockParent, DELETED_RESOURCE)).getResponse()) {
            assertEquals(GONE, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testPatchCreate() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockBundler.getAuditService()).thenReturn(new DefaultAuditService() {});

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions, true,
                null, BASE_URL);
        try (final Response res = patchHandler.updateResource(patchHandler.initialize(mockParent,
                MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testPatchCreateDeleted() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockBundler.getAuditService()).thenReturn(new DefaultAuditService() {});

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions, true,
                null, BASE_URL);
        try (final Response res = patchHandler.updateResource(patchHandler.initialize(mockParent,
                DELETED_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testPatchCreateMissingParent() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn("parent/" + RESOURCE_NAME);

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions, true,
                null, BASE_URL);
        checkConflict(() -> patchHandler.initialize(MISSING_RESOURCE, MISSING_RESOURCE));
        checkConflict(() -> patchHandler.initialize(DELETED_RESOURCE, MISSING_RESOURCE));
        when(mockParent.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        checkConflict(() -> patchHandler.initialize(mockParent, MISSING_RESOURCE));
        assertDoesNotThrow(() -> patchHandler.initialize(MISSING_RESOURCE, mockResource), "Check an existing resource");
    }

    @Test
    void testBadAudit() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.BasicContainer);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.BasicContainer.getURI()).rel(TYPE).build());
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockBundler.getAuditService()).thenReturn(new DefaultAuditService() {});
        // will never store audit
        doThrow(new TrellisRuntimeException("Expected exception")).when(mockResourceService).add(any(Node.class),
                any(DatasetGraph.class));

        final PatchHandler handler = new PatchHandler(mockLdpRequest, "", mockBundler, extensions, false,
                null, null);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> handler.updateResource(builder),
                "No exception thrown when there is an error in the audit backend!");
    }

    @Test
    void testPatchLdprs() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, BASE_URL);
        try (final Response res = patchHandler.updateResource(patchHandler.initialize(mockParent,
                mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testEntity() {
        final Quad quad = Quad.create(PreferUserManaged, identifier, RDFS.Nodes.label, createLiteralString("A label"));

        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockResource.stream(PreferUserManaged)).thenAnswer(x -> of(quad));
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getBaseUrl()).thenReturn("http://localhost/");

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, null);
        try (final Response res = patchHandler.updateResource(patchHandler.initialize(mockParent,
                mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            verify(mockIoService).update(any(Graph.class), eq(INSERT), eq(SPARQL_UPDATE),
                    eq("http://localhost/resource"));
            verify(mockResourceService).replace(any(Metadata.class), any(DatasetGraph.class));
        }
    }

    @Test
    void testAcl() {
        when(mockLdpRequest.getExt()).thenReturn(ACL);
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getBaseUrl()).thenReturn("http://localhost/");

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, null);
        try (final Response res = patchHandler.updateResource(patchHandler.initialize(mockParent,
                mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);

            final ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
            verify(mockNotificationService).emit(notification.capture());
            assertEquals(Optional.of("http://localhost/resource?ext=acl"),
                    notification.getValue().getObject().map(Node::getURI));
            verify(mockIoService).update(any(Graph.class), eq(INSERT), eq(SPARQL_UPDATE),
                    eq("http://localhost/resource?ext=acl"));
            verify(mockResourceService).replace(any(Metadata.class), any(DatasetGraph.class));
        }
    }

    @Test
    void testRootResource() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn("");
        when(mockLdpRequest.getBaseUrl()).thenReturn("http://localhost/");

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, null);
        try (final Response res = patchHandler.updateResource(patchHandler.initialize(MISSING_RESOURCE,
                mockParent)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);

            final ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
            verify(mockNotificationService).emit(notification.capture());
            assertEquals(Optional.of("http://localhost/"),
                    notification.getValue().getObject().map(Node::getURI));
            verify(mockIoService).update(any(Graph.class), eq(INSERT), eq(SPARQL_UPDATE),
                    eq("http://localhost/"));
            verify(mockResourceService).replace(any(Metadata.class), any(DatasetGraph.class));
        }
    }

    @Test
    void testPreferRepresentation() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getPrefer()).thenReturn(Prefer.valueOf(RETURN_REPRESENTATION));

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, null);
        try (final Response res = patchHandler.updateResource(patchHandler.initialize(mockParent,
                mockResource)).build()) {
            assertEquals(OK, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(RETURN_REPRESENTATION, res.getHeaderString(PREFERENCE_APPLIED),
                    "Incorrect Preference-Applied header!");
            assertTrue(TEXT_TURTLE_TYPE.isCompatible(res.getMediaType()), ERR_CONTENT_TYPE);
            assertTrue(res.getMediaType().isCompatible(TEXT_TURTLE_TYPE), ERR_CONTENT_TYPE);
            assertNull(res.getHeaderString(ACCEPT_RANGES), "Unexpected Accept-Ranges header!");
            assertNull(res.getHeaderString(ACCEPT_POST), "Unexpected Accept-Post header!");
            assertAll("Check LDP type Link headers", checkLdpType(res, LDP.RDFSource));
        }
    }

    @Test
    void testError() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        doThrow(new TrellisRuntimeException("Expected exception"))
            .when(mockResourceService).replace(any(Metadata.class), any(DatasetGraph.class));

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, null);
        final Response.ResponseBuilder builder = patchHandler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> patchHandler.updateResource(builder),
                "No exception thrown when the backend triggers an exception!");
    }

    @Test
    void testNoLdpRsSupport() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockResourceService.supportedInteractionModels()).thenReturn(emptySet());

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, null);
        try (final Response res = assertThrows(BadRequestException.class, () ->
                patchHandler.initialize(mockParent, mockResource),
                "No exception for an unsupported IXN model!").getResponse()) {
            assertEquals(BAD_REQUEST, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertTrue(res.getLinks().stream().anyMatch(link ->
                    link.getUri().toString().equals(UnsupportedInteractionModel.getURI()) &&
                    link.getRel().equals(LDP.constrainedBy.getURI())), "Missing Link header with constraint!");
        }
    }

    @Test
    void testError2() {
        when(mockLdpRequest.getContentType()).thenReturn(APPLICATION_SPARQL_UPDATE);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        doThrow(TrellisRuntimeException.class).when(mockIoService)
            .update(any(Graph.class), eq(INSERT), eq(SPARQL_UPDATE), eq(BASE_URL + RESOURCE_NAME));

        final PatchHandler patchHandler = new PatchHandler(mockLdpRequest, INSERT, mockBundler, extensions,
                false, null, BASE_URL);
        final Response.ResponseBuilder builder = patchHandler.initialize(mockParent, mockResource);
        try (final Response res = assertThrows(BadRequestException.class, () -> patchHandler.updateResource(builder),
                "No exception when the update triggers an error!").getResponse()) {
            assertEquals(BAD_REQUEST, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }
}

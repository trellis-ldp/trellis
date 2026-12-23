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
package org.trellisldp.http.impl;

import static jakarta.ws.rs.core.Link.fromUri;
import static jakarta.ws.rs.core.MediaType.TEXT_PLAIN_TYPE;
import static jakarta.ws.rs.core.Response.Status.NO_CONTENT;
import static java.util.Collections.emptySet;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.http.HttpConstants.ACL;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_PURGE_BINARY_ON_DELETE;
import static org.trellisldp.http.RdfMediaType.TEXT_TURTLE;
import static org.trellisldp.vocabulary.Trellis.UnsupportedInteractionModel;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.DefaultAuditService;
import org.trellisldp.vocabulary.LDP;

/**
 * @author acoburn
 */
class DeleteHandlerTest extends BaseTestHandler {

    @AfterEach
    void cleanup() {
        System.clearProperty(CONFIG_HTTP_PURGE_BINARY_ON_DELETE);
    }

    @Test
    void testDelete() {
        System.setProperty(CONFIG_HTTP_PURGE_BINARY_ON_DELETE, "true");
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, null);
        try (final Response res = handler.deleteResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testDeleteWithBinaryPurge() {
        // Use the documented key, rather than the constant, to catch a misspelled constant
        System.setProperty("trellis.http.purge-binary-on-delete", "true");
        final Node binaryLocation = createURI("file:///binary");
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockResource.getBinaryMetadata()).thenReturn(of(BinaryMetadata.builder(binaryLocation).build()));
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, null);
        try (final Response res = handler.deleteResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
        verify(mockBinaryService).purgeContent(binaryLocation);
    }

    @Test
    void testDeleteWithoutBinaryPurge() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockResource.getBinaryMetadata()).thenReturn(of(BinaryMetadata.builder(createURI("file:///binary"))
                    .build()));
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, null);
        try (final Response res = handler.deleteResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
        verify(mockBinaryService, never()).purgeContent(any(Node.class));
    }

    @Test
    void testBadAudit() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.BasicContainer);
        when(mockTrellisRequest.getLink()).thenReturn(fromUri(LDP.BasicContainer.getURI()).rel("type").build());
        when(mockTrellisRequest.getContentType()).thenReturn(TEXT_TURTLE);
        // will never store audit
        doThrow(new TrellisRuntimeException("Expected exception")).when(mockResourceService).add(any(Node.class),
                any(DatasetGraph.class));
        final AuditService badAuditService = new DefaultAuditService() {};
        when(mockBundler.getAuditService()).thenReturn(badAuditService);
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, null);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> handler.deleteResource(builder),
                "No exception thrown when the backend reports an exception!");
    }

    @Test
    void testDeleteError() {
        doThrow(new TrellisRuntimeException("Expected exception"))
            .when(mockResourceService).delete(any(Metadata.class));
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, BASE_URL);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> handler.deleteResource(builder),
                "No exception thrown when the backend reports an exception!");
    }

    @Test
    void testDeletePersistenceSupport() {
        when(mockResourceService.supportedInteractionModels()).thenReturn(emptySet());
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, BASE_URL);
        try (final Response res = assertThrows(WebApplicationException.class, () ->
                handler.initialize(mockParent, mockResource)).getResponse()) {
            assertTrue(res.getLinks().stream().anyMatch(link ->
                link.getUri().toString().equals(UnsupportedInteractionModel.getURI()) &&
                link.getRel().equals(LDP.constrainedBy.getURI())), "Missing Link headers");
            assertEquals(TEXT_PLAIN_TYPE, res.getMediaType(), "Incorrect media type");
        }
    }

    @Test
    void testDeleteACLError() {
        doThrow(new TrellisRuntimeException("Expected exception"))
            .when(mockResourceService).replace(any(Metadata.class), any(DatasetGraph.class));
        when(mockTrellisRequest.getExt()).thenReturn(ACL);
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, BASE_URL);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> handler.deleteResource(builder),
                "No exception thrown when an ACL couldn't be deleted!");
    }

    @Test
    void testDeleteACLAuditError() {
        doThrow(new TrellisRuntimeException("Expected exception")).when(mockResourceService).add(any(Node.class),
                any(DatasetGraph.class));
        when(mockTrellisRequest.getExt()).thenReturn(ACL);
        final DeleteHandler handler = new DeleteHandler(mockTrellisRequest, mockBundler, extensions, BASE_URL);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> handler.deleteResource(builder),
                "No exception thrown when an ACL audit stream couldn't be written!");
    }
}

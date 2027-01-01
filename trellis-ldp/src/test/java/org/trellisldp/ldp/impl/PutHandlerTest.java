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
import static jakarta.ws.rs.core.MediaType.TEXT_PLAIN;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static jakarta.ws.rs.core.Response.Status.CREATED;
import static jakarta.ws.rs.core.Response.Status.NO_CONTENT;
import static java.util.Collections.emptySet;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.http.RdfMediaType.TEXT_TURTLE;
import static org.trellisldp.vocabulary.Trellis.UnsupportedInteractionModel;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.DatasetGraph;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.DefaultAuditService;
import org.trellisldp.http.HttpConstants;
import org.trellisldp.vocabulary.LDP;

/**
 * @author acoburn
 */
class PutHandlerTest extends BaseTestHandler {

    private static final String CHECK_RDF_PUT_INTERACTION = "Check RDF PUT interactions";
    private static final String CHECK_BINARY_PUT_INTERACTION = "Check binary PUT interactions";

    private final BinaryMetadata testBinary = BinaryMetadata.builder(createURI("file:///binary.txt"))
        .mimeType("text/plain").build();

    @Test
    void testPutConflict() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.BasicContainer);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.DirectContainer.getURI()).rel(TYPE).build());
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, "http://example.com/");
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        try (final Response res = assertThrows(WebApplicationException.class, () -> handler.setResource(builder),
                "No exception when trying to invalidly change IXN models!").getResponse()) {
            assertEquals(CONFLICT, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testPutNoConflict() {
        try {
            System.setProperty(HttpConstants.CONFIG_HTTP_LDP_MODEL_MODIFICATIONS, "false");
            when(mockResource.getInteractionModel()).thenReturn(LDP.BasicContainer);
            when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.DirectContainer.getURI()).rel(TYPE)
                    .build());
            when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);

            final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, "http://example.com/");

            // Update an existing resource
            try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
                assertEquals(NO_CONTENT, res.getStatusInfo());
            }
        } finally {
            System.clearProperty(HttpConstants.CONFIG_HTTP_LDP_MODEL_MODIFICATIONS);
        }
    }

    @Test
    void testBadAudit() {
        when(mockBundler.getAuditService()).thenReturn(new DefaultAuditService() {});
        when(mockResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.BasicContainer.getURI()).rel(TYPE).build());
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        doThrow(new TrellisRuntimeException("Expected exception")).when(mockResourceService).add(any(Node.class),
                any(DatasetGraph.class));

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> handler.setResource(builder),
                "No exception when the audit backend completes exceptionally!");
    }

    @Test
    void testNoVersioning() {
        final MementoService mockMementoService = mock(MementoService.class);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockBundler.getMementoService()).thenReturn(mockMementoService);

        try {
            System.setProperty(HttpConstants.CONFIG_HTTP_VERSIONING, "false");
            System.setProperty(HttpConstants.CONFIG_HTTP_LDP_MODEL_MODIFICATIONS, "false");
            final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
            try (final Response res = handler.updateMemento(handler.setResource(handler.initialize(mockParent,
                    MISSING_RESOURCE))).build()) {
                assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);

                verify(mockMementoService, never()).put(any(ResourceService.class), any(Node.class));
            }

        } finally {
            System.clearProperty(HttpConstants.CONFIG_HTTP_VERSIONING);
            System.clearProperty(HttpConstants.CONFIG_HTTP_LDP_MODEL_MODIFICATIONS);
        }
    }

    @Test
    void testPutNoLdpLinkType() {
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockLdpRequest.getLink()).thenReturn(null);

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.RDFSource));

            verify(mockBinaryService, never()).setContent(any(BinaryMetadata.class), any(InputStream.class));
            verify(mockIoService).read(any(InputStream.class), eq(TURTLE), eq(BASE_URL + RESOURCE_NAME));
        }
    }

    @Test
    void testPutLdpResourceContainer() {
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.Container.getURI()).rel(TYPE).build());
        when(mockResource.getContainer()).thenReturn(empty());

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.Container));

            verify(mockBinaryService, never()).setContent(any(BinaryMetadata.class), any(InputStream.class));
            verify(mockIoService).read(any(InputStream.class), eq(TURTLE), eq(BASE_URL + RESOURCE_NAME + "/"));
        }
    }

    @Test
    void testPutLdpResourceContainerContained() {
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.Container.getURI()).rel(TYPE).build());

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.Container));

            verify(mockBinaryService, never()).setContent(any(BinaryMetadata.class), any(InputStream.class));
            verify(mockIoService).read(any(InputStream.class), eq(TURTLE), eq(BASE_URL + RESOURCE_NAME + "/"));
        }
    }

    @Test
    void testPutMissingParent() {
        when(mockLdpRequest.getPath()).thenReturn("missing/" + RESOURCE_NAME);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        checkConflict(() -> handler.initialize(MISSING_RESOURCE, MISSING_RESOURCE));
        checkConflict(() -> handler.initialize(DELETED_RESOURCE, MISSING_RESOURCE));
        checkConflict(() -> handler.initialize(MISSING_RESOURCE, DELETED_RESOURCE));
        assertDoesNotThrow(() -> handler.initialize(MISSING_RESOURCE, mockResource), "Check an existing resource");
    }

    @Test
    void testPutParentNotContainer() {
        when(mockLdpRequest.getPath()).thenReturn("parent/" + RESOURCE_NAME);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockParent.getInteractionModel()).thenReturn(LDP.RDFSource);

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        checkConflict(() -> handler.initialize(mockParent, MISSING_RESOURCE));
    }

    @Test
    void testPutDeletedRoot() {
        when(mockLdpRequest.getPath()).thenReturn("");
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        assertDoesNotThrow(() -> handler.initialize(MISSING_RESOURCE, DELETED_RESOURCE), "Check the root resource");
    }

    @Test
    void testPutLdpBinaryResourceNoLdpLink() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_PLAIN);
        when(mockLdpRequest.getLink()).thenReturn(null);

        final PutHandler handler = buildPutHandler(RESOURCE_SIMPLE, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_BINARY_PUT_INTERACTION, checkBinaryPut(res));
        }
    }

    @Test
    void testPutLdpBinaryResource() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockResource.getBinaryMetadata()).thenReturn(of(testBinary));
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_PLAIN);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.NonRDFSource.getURI()).rel(TYPE).build());

        final PutHandler handler = buildPutHandler(RESOURCE_SIMPLE, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_BINARY_PUT_INTERACTION, checkBinaryPut(res));
        }
    }

    @Test
    void testPutLdpBinaryResourceNoContentType() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockResource.getBinaryMetadata()).thenReturn(of(testBinary));
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.NonRDFSource.getURI()).rel(TYPE).build());
        when(mockLdpRequest.getContentType()).thenReturn(null);

        final PutHandler handler = buildPutHandler(RESOURCE_SIMPLE, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll("Check Binary PUT interactions w/o contentType", checkBinaryPut(res));
        }
    }

    @Test
    void testPutLdpNRDescription() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockResource.getBinaryMetadata()).thenReturn(of(testBinary));
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.RDFSource.getURI()).rel(TYPE).build());

        final PutHandler handler = buildPutHandler("/simpleLiteral.ttl", null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_RDF_PUT_INTERACTION, checkRdfPut(res));
        }
    }

    @Test
    void testPutLdpNRDescription2() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockResource.getBinaryMetadata()).thenReturn(of(testBinary));
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);

        final PutHandler handler = buildPutHandler("/simpleLiteral.ttl", null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_RDF_PUT_INTERACTION, checkRdfPut(res));
        }
    }

    @Test
    void testPutLdpResourceEmpty() {
        final PutHandler handler = buildPutHandler(RESOURCE_EMPTY, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_RDF_PUT_INTERACTION, checkRdfPut(res));
        }
    }

    @Test
    void testRdfToNonRDFSource() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.NonRDFSource.getURI()).rel(TYPE).build());

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        try (final Response res = handler.setResource(handler.initialize(mockParent, mockResource)).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertAll(CHECK_RDF_PUT_INTERACTION, checkRdfPut(res));
        }
    }

    @Test
    void testUnsupportedType() {
        when(mockResourceService.supportedInteractionModels()).thenReturn(emptySet());
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.Resource.getURI()).rel(TYPE).build());

        final PutHandler handler = buildPutHandler(RESOURCE_TURTLE, null);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        try (final Response res = assertThrows(BadRequestException.class, () -> handler.setResource(builder),
                "No exception when the interaction model isn't supported!").getResponse()) {
            assertEquals(BAD_REQUEST, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertTrue(res.getLinks().stream().anyMatch(link ->
                    link.getUri().toString().equals(UnsupportedInteractionModel.getURI()) &&
                    link.getRel().equals(LDP.constrainedBy.getURI())), "Missing constraint header!");
        }
    }

    @Test
    void testError() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockLdpRequest.getPath()).thenReturn(RESOURCE_NAME);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_PLAIN);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.NonRDFSource.getURI()).rel(TYPE).build());
        doThrow(new TrellisRuntimeException("Expected exception"))
            .when(mockResourceService).replace(any(Metadata.class), any(DatasetGraph.class));

        final PutHandler handler = buildPutHandler(RESOURCE_SIMPLE, null);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
        assertThrows(TrellisRuntimeException.class, () -> handler.setResource(builder),
                "No exception when there's a problem with the backend!");
    }

    @Test
    void testMementoError() {
        final MementoService mockMementoService = mock(MementoService.class);
        when(mockBundler.getMementoService()).thenReturn(mockMementoService);
        doCallRealMethod().when(mockMementoService).put(any(ResourceService.class), any(Node.class));
        doThrow(new TrellisRuntimeException("Expected error")).when(mockMementoService).put(any());

        final PutHandler handler = buildPutHandler(RESOURCE_SIMPLE, null);
        try (final Response res = handler.updateMemento(handler.setResource(handler.initialize(mockParent,
                mockResource))).build()) {
            assertEquals(NO_CONTENT, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    @Test
    void testBinaryError() throws IOException {
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_PLAIN);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.NonRDFSource.getURI()).rel(TYPE).build());
        doThrow(new TrellisRuntimeException("Expected exception"))
            .when(mockBinaryService).setContent(any(BinaryMetadata.class), any(InputStream.class));

        try (final InputStream entity = getClass().getResource(RESOURCE_SIMPLE).openStream()) {
            final PutHandler handler = new PutHandler(mockLdpRequest, entity, mockBundler, extensions,
                    false, null);
            final Response.ResponseBuilder builder = handler.initialize(mockParent, mockResource);
            assertThrows(TrellisRuntimeException.class, () -> handler.setResource(builder),
                            "No exception when there's a problem with the backend binary service!");
        }
    }

    private PutHandler buildPutHandler(final String resourceName, final String baseUrl) {
        try {
            return new PutHandler(mockLdpRequest, getClass().getResource(resourceName).openStream(), mockBundler,
                            extensions, false, baseUrl);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Stream<Executable> checkRdfPut(final Response res) {
        return Stream.of(
                () -> assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.RDFSource)),
                () -> verify(mockBinaryService, never().description("Binary service shouldn't have been called!"))
                             .setContent(any(BinaryMetadata.class), any(InputStream.class)),
                () -> verify(mockIoService, description("IOService should have been called with an RDF resource"))
                             .read(any(InputStream.class), any(Lang.class), anyString()));
    }

    private Stream<Executable> checkBinaryPut(final Response res) {
        return Stream.of(
                () -> assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.NonRDFSource)),
                () -> verify(mockBinaryService, description("BinaryService should have been called to set content!"))
                            .setContent(any(BinaryMetadata.class), any(InputStream.class)),
                () -> verify(mockIoService, never().description("IOService shouldn't have been called with a Binary!"))
                            .read(any(InputStream.class), any(Lang.class), anyString()));
    }
}

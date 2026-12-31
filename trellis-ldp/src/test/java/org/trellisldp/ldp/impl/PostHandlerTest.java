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
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static jakarta.ws.rs.core.MediaType.TEXT_PLAIN;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.CREATED;
import static java.net.URI.create;
import static java.util.Collections.emptySet;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.riot.Lang.JSONLD;
import static org.apache.jena.riot.Lang.NTRIPLES;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.http.RdfMediaType.TEXT_TURTLE;
import static org.trellisldp.vocabulary.Trellis.UnsupportedInteractionModel;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.Response;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.DefaultAuditService;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;

/**
 * @author acoburn
 */
class PostHandlerTest extends BaseTestHandler {

    private static final String ERR_LOCATION = "Incorrect Location header!";
    private static final String NEW_RESOURCE = "newresource";

    @Test
    void testPostLdprs() throws IOException {
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.RDFSource.getURI()).rel(TYPE).build());

        final PostHandler handler = buildPostHandler(RESOURCE_EMPTY, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.RDFSource));
        }
    }

    @Test
    void testPostLdpc() throws IOException {
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.Container.getURI()).rel(TYPE).build());

        final PostHandler handler = buildPostHandler(RESOURCE_EMPTY, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE + "/"), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.Container));
        }
    }

    @Test
    void testBadAudit() throws IOException {
        when(mockResource.getInteractionModel()).thenReturn(LDP.BasicContainer);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.BasicContainer.getURI()).rel(TYPE).build());
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_TURTLE);
        when(mockBundler.getAuditService()).thenReturn(new DefaultAuditService() {});
        doThrow(new TrellisRuntimeException("Expected exception")).when(mockResourceService).add(any(Node.class),
                any(DatasetGraph.class));

        final PostHandler handler = buildPostHandler(RESOURCE_TURTLE, null, null);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, MISSING_RESOURCE);
        assertThrows(TrellisRuntimeException.class, () -> handler.createResource(builder),
                "No exception when the backend audit service throws an error!");
    }

    @Test
    void testDefaultType1() throws IOException {
        final PostHandler handler = buildPostHandler(RESOURCE_EMPTY, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.RDFSource));
        }
    }

    @Test
    void testDefaultType2() throws IOException {
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_PLAIN);

        final PostHandler handler = buildPostHandler(RESOURCE_SIMPLE, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, DELETED_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.NonRDFSource));
        }
    }

    @Test
    void testDefaultType3() throws IOException {
        when(mockLdpRequest.getLink()).thenReturn(null);

        final PostHandler handler = buildPostHandler(RESOURCE_EMPTY, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.RDFSource));
        }
    }

    @Test
    void testDefaultType4() throws IOException {
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_PLAIN);
        when(mockLdpRequest.getLink()).thenReturn(null);

        final PostHandler handler = buildPostHandler(RESOURCE_SIMPLE, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.NonRDFSource));
        }
    }

    @Test
    void testDefaultType5() throws IOException {
        when(mockLdpRequest.getContentType()).thenReturn("text/turtle");

        final PostHandler handler = buildPostHandler(RESOURCE_EMPTY, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.RDFSource));
        }
    }

    @Test
    void testUnsupportedType() throws IOException {
        when(mockResourceService.supportedInteractionModels()).thenReturn(emptySet());
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.Container.getURI()).rel(TYPE).build());

        final PostHandler handler = buildPostHandler(RESOURCE_EMPTY, NEW_RESOURCE, null);
        try (final Response res = assertThrows(BadRequestException.class,
                    () -> handler.initialize(mockParent, MISSING_RESOURCE),
                "No exception thrown when the IXN model isn't supported!").getResponse()) {
            assertEquals(BAD_REQUEST, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertTrue(res.getLinks().stream().anyMatch(link ->
                    link.getUri().toString().equals(UnsupportedInteractionModel.getURI()) &&
                    link.getRel().equals(LDP.constrainedBy.getURI())), "Missing constraint Link header!");
        }
    }

    @Test
    void testRdfEntity() throws IOException {
        final Triple triple = Triple.create(createURI(BASE_URL + NEW_RESOURCE), DC.title,
                        createLiteralString("A title"));

        when(mockIoService.supportedWriteSyntaxes()).thenReturn(List.of(TURTLE, JSONLD, NTRIPLES));
        when(mockIoService.read(any(), eq(TURTLE), any())).thenAnswer(x -> Stream.of(triple));
        when(mockLdpRequest.getContentType()).thenReturn("text/turtle");

        final PostHandler handler = buildPostHandler(RESOURCE_TURTLE, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.RDFSource));

            verify(mockBinaryService, never()).setContent(any(BinaryMetadata.class), any(InputStream.class));
            verify(mockIoService).read(any(InputStream.class), eq(TURTLE), eq(BASE_URL + NEW_RESOURCE));
            verify(mockResourceService).create(any(Metadata.class), any(DatasetGraph.class));
        }
    }

    @Test
    void testBinaryEntity() throws IOException {
        when(mockLdpRequest.getContentType()).thenReturn(TEXT_PLAIN);

        final PostHandler handler = buildPostHandler(RESOURCE_SIMPLE, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.NonRDFSource));
            final Link description = res.getLink("describedby");
            assertEquals(BASE_URL + NEW_RESOURCE + "?ext=description", description.getUri().toString());
            assertEquals(BASE_URL + NEW_RESOURCE, description.getParams().get("anchor"));
            assertAll("Check Binary response", checkBinaryEntityResponse(TEXT_PLAIN));
        }
    }

    @Test
    void testBinaryEntityNoContentType() throws IOException {
        when(mockLdpRequest.getContentType()).thenReturn(null);
        when(mockLdpRequest.getLink()).thenReturn(fromUri(LDP.NonRDFSource.getURI()).rel(TYPE).build());

        final PostHandler handler = buildPostHandler(RESOURCE_SIMPLE, NEW_RESOURCE, null);
        try (final Response res = handler.createResource(handler.initialize(mockParent, MISSING_RESOURCE)).build()) {
            assertEquals(CREATED, res.getStatusInfo(), ERR_RESPONSE_CODE);
            assertEquals(create(BASE_URL + NEW_RESOURCE), res.getLocation(), ERR_LOCATION);
            assertAll(CHECK_LINK_TYPES, checkLdpType(res, LDP.NonRDFSource));
            assertAll("Check Binary response", checkBinaryEntityResponse(APPLICATION_OCTET_STREAM));
        }
    }

    @Test
    void testRdfIOError() throws IOException {
        final Triple triple = Triple.create(createURI(BASE_URL + NEW_RESOURCE), DC.title,
                        createLiteralString("A title"));

        when(mockIoService.supportedWriteSyntaxes()).thenReturn(List.of(TURTLE, JSONLD, NTRIPLES));
        when(mockIoService.read(any(), eq(TURTLE), any())).thenAnswer(x -> Stream.of(triple));
        when(mockLdpRequest.getContentType()).thenReturn("text/turtle");

        final InputStream ioStream = getClass().getResource(RESOURCE_TURTLE).openStream();
        ioStream.close();
        final PostHandler handler = new PostHandler(mockLdpRequest, root, NEW_RESOURCE, ioStream, mockBundler,
                extensions, null);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, MISSING_RESOURCE);
        assertThrows(BadRequestException.class, () -> handler.createResource(builder));
    }


    @Test
    void testError() throws IOException {
        doThrow(new TrellisRuntimeException("Expected exception"))
            .when(mockResourceService).create(any(Metadata.class), any(DatasetGraph.class));
        when(mockLdpRequest.getContentType()).thenReturn("text/turtle");

        final PostHandler handler = buildPostHandler(RESOURCE_EMPTY, NEW_RESOURCE, BASE_URL);
        final Response.ResponseBuilder builder = handler.initialize(mockParent, MISSING_RESOURCE);
        assertThrows(TrellisRuntimeException.class, () -> handler.createResource(builder),
                "No exception thrown when the backend errors!");
    }

    private PostHandler buildPostHandler(final String resourceName, final String id, final String baseUrl)
                    throws IOException {
        return new PostHandler(mockLdpRequest, root, id, getClass().getResource(resourceName).openStream(),
                mockBundler, extensions, baseUrl);
    }

    private Stream<Executable> checkBinaryEntityResponse(final String contentType) {
        return Stream.of(
                () -> verify(mockResourceService, description("ResourceService::create not called!"))
                            .create(any(Metadata.class), any(DatasetGraph.class)),
                () -> verify(mockIoService, never().description("entity shouldn't be read!")).read(any(), any(), any()),
                () -> verify(mockBinaryService, description("content not set on binary service!"))
                            .setContent(metadataArgument.capture(), any(InputStream.class)),
                () -> assertEquals(of(contentType), metadataArgument.getValue().getMimeType(), "Invalid content-type"),
                () -> assertTrue(metadataArgument.getValue().getIdentifier().getURI().startsWith("file:///"),
                                 "Invalid binary ID!"));
    }
}

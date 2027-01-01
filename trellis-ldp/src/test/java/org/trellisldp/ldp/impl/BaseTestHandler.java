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

import static jakarta.ws.rs.HttpMethod.DELETE;
import static jakarta.ws.rs.HttpMethod.GET;
import static jakarta.ws.rs.HttpMethod.HEAD;
import static jakarta.ws.rs.HttpMethod.OPTIONS;
import static jakarta.ws.rs.HttpMethod.PATCH;
import static jakarta.ws.rs.HttpMethod.POST;
import static jakarta.ws.rs.HttpMethod.PUT;
import static jakarta.ws.rs.core.HttpHeaders.ALLOW;
import static jakarta.ws.rs.core.Link.TYPE;
import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.time.Instant.ofEpochSecond;
import static java.util.Collections.singletonMap;
import static java.util.Optional.empty;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toSet;
import static java.util.stream.Stream.concat;
import static java.util.stream.Stream.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.riot.Lang.JSONLD;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.openMocks;
import static org.trellisldp.api.Syntax.SPARQL_UPDATE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.http.HttpConstants.ACL;
import static org.trellisldp.http.RdfMediaType.TEXT_TURTLE_TYPE;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.IOService;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.NoopMementoService;
import org.trellisldp.api.NotificationService;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.http.DefaultTimemapGenerator;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.impl.HttpUtils;
import org.trellisldp.ldp.LdpConstraintService;
import org.trellisldp.ldp.LdpRequest;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Base class for the HTTP handler tests.
 */
class BaseTestHandler {

    static final String ERR_RESPONSE_CODE = "Incorrect response code!";
    static final String CHECK_LINK_TYPES = "Check LDP type link headers";
    static final String RESOURCE_SIMPLE = "/simpleData.txt";
    static final String RESOURCE_TURTLE = "/simpleTriple.ttl";
    static final String RESOURCE_EMPTY = "/emptyData.txt";
    static final String RESOURCE_NAME = "resource";

    static final String BASE_URL = "http://example.org/";
    static final Node root = createURI(TRELLIS_DATA_PREFIX);
    static final Node identifier = createURI(TRELLIS_DATA_PREFIX + RESOURCE_NAME);
    static final Instant time = ofEpochSecond(1496262729);
    static final Map<String, Node> extensions = singletonMap(ACL, Trellis.PreferAccessControl);

    private static final Set<Node> allInteractionModels = new HashSet<>(List.of(LDP.Resource, LDP.RDFSource,
            LDP.NonRDFSource, LDP.Container, LDP.BasicContainer, LDP.DirectContainer, LDP.IndirectContainer));

    private final AuditService auditService = new AuditService() { };
    private final MementoService mementoService = new NoopMementoService();

    @Mock
    protected ServiceBundler mockBundler;

    @Mock
    protected ResourceService mockResourceService;

    @Mock
    protected NotificationService mockNotificationService;

    @Mock
    protected IOService mockIoService;

    @Mock
    protected BinaryService mockBinaryService;

    @Mock
    protected Binary mockBinary;

    @Mock
    protected Resource mockResource, mockParent;

    @Mock
    protected LdpRequest mockLdpRequest;

    @Captor
    protected ArgumentCaptor<BinaryMetadata> metadataArgument;

    @BeforeEach
    void setUp() {
        openMocks(this);

        setUpBundler();
        setUpResourceService();
        setUpBinaryService();
        setUpIoService();
        setUpResources();

        when(mockLdpRequest.getPath()).thenReturn("");
        when(mockLdpRequest.getBaseUrl()).thenReturn(BASE_URL);
        when(mockLdpRequest.getAcceptableMediaTypes()).thenReturn(List.of(TEXT_TURTLE_TYPE));
        when(mockLdpRequest.getHeaders()).thenReturn(new MultivaluedHashMap<>());
    }

    Stream<Executable> checkAllowHeader(final Response res, final List<String> methods) {
        final String allow = res.getHeaderString(ALLOW);
        return concat(of(() -> assertNotNull(allow, "Missing Allow header!")),
                of(GET, HEAD, OPTIONS, PUT, DELETE, POST, PATCH).map(m -> checkAllowHeader(methods, allow, m)));
    }

    private static Executable checkAllowHeader(final List<String> expected, final String actual, final String method) {
        final boolean expectation = expected.contains(method);
        return () -> assertEquals(expectation, actual.contains(method), "Expecting method " + method + " to be "
                + (expectation ? "present" : "absent"));
    }

    Stream<Executable> checkLdpType(final Response res, final Node type) {
        final Set<String> types = HttpUtils.ldpResourceTypes(type).map(Node::getURI).collect(toSet());
        final Set<String> responseTypes = res.getLinks().stream().filter(link -> TYPE.equals(link.getRel()))
            .map(link -> link.getUri().toString()).collect(toSet());
        return of(LDP.Resource, LDP.RDFSource, LDP.NonRDFSource, LDP.Container, LDP.BasicContainer, LDP.DirectContainer,
                LDP.IndirectContainer).map(t -> checkLdpType(types, responseTypes, t));
    }

    private static Executable checkLdpType(final Set<String> expected, final Set<String> actual, final Node type) {
        final boolean expectation = expected.contains(type.getURI());
        return () -> assertEquals(expectation, actual.contains(type.getURI()), "Expecting " + type + " to be "
                + (expectation ? "present" : "absent"));
    }

    static Predicate<Link> hasLink(final Node iri, final String rel) {
        return link -> rel.equals(link.getRel()) && iri.getURI().equals(link.getUri().toString());
    }

    static Predicate<Link> hasType(final Node iri) {
        return hasLink(iri, TYPE);
    }

    private void setUpResourceService() {
        when(mockResourceService.supportedInteractionModels()).thenReturn(allInteractionModels);
        when(mockResourceService.get(any(Node.class))).thenAnswer(inv -> mockResource);
        when(mockResourceService.unskolemize(any(Node.class))).thenCallRealMethod();
        when(mockResourceService.skolemize(any(Node.class))).thenCallRealMethod();
        when(mockResourceService.toInternal(any(Node.class), any())).thenCallRealMethod();
        when(mockResourceService.toExternal(any(Node.class), any())).thenCallRealMethod();

        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());
    }

    private void setUpBinaryService() {
        when(mockBinary.getContent(3, 10))
                        .thenReturn(new ByteArrayInputStream("e input".getBytes(UTF_8)));
        when(mockBinary.getContent())
                        .thenReturn(new ByteArrayInputStream("Some input stream".getBytes(UTF_8)));
        when(mockBinary.size()).thenReturn(17L);
        when(mockBinaryService.generateIdentifier(any(Node.class))).thenReturn("file:///" + randomUUID());
        when(mockBinaryService.get(any(Node.class))).thenAnswer(inv -> mockBinary);
        doAnswer(inv -> {
            ((InputStream) inv.getArguments()[1]).readAllBytes();
            return null;
        }).when(mockBinaryService).setContent(any(BinaryMetadata.class), any(InputStream.class));
    }

    private void setUpBundler() {
        when(mockBundler.getResourceService()).thenReturn(mockResourceService);
        when(mockBundler.getBinaryService()).thenReturn(mockBinaryService);
        when(mockBundler.getIOService()).thenReturn(mockIoService);
        when(mockBundler.getAuditService()).thenReturn(auditService);
        when(mockBundler.getMementoService()).thenReturn(mementoService);
        when(mockBundler.getNotificationService()).thenReturn(mockNotificationService);
        when(mockBundler.getConstraintServices()).thenReturn(List.of(new LdpConstraintService()));
        when(mockBundler.getTimemapGenerator()).thenReturn(new DefaultTimemapGenerator());
    }

    private void setUpIoService() {
        when(mockIoService.supportedReadSyntaxes()).thenReturn(List.of(TURTLE, JSONLD));
        when(mockIoService.supportedWriteSyntaxes()).thenReturn(List.of(TURTLE, JSONLD));
        when(mockIoService.supportedUpdateSyntaxes()).thenReturn(List.of(SPARQL_UPDATE));
    }

    protected static void checkConflict(final Executable executable) {
        try (final Response res = assertThrows(ClientErrorException.class, executable).getResponse()) {
            assertEquals(CONFLICT, res.getStatusInfo(), ERR_RESPONSE_CODE);
        }
    }

    private void setUpResources() {
        when(mockResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockResource.getContainer()).thenReturn(Optional.of(root));
        when(mockResource.getIdentifier()).thenReturn(identifier);
        when(mockResource.getBinaryMetadata()).thenReturn(empty());
        when(mockResource.getModified()).thenReturn(time);
        doCallRealMethod().when(mockResource).getRevision();

        when(mockParent.getInteractionModel()).thenReturn(LDP.Container);
        when(mockParent.getIdentifier()).thenReturn(root);
        when(mockParent.getMembershipResource()).thenReturn(empty());
        when(mockParent.getModified()).thenReturn(time);
        doCallRealMethod().when(mockParent).getRevision();
    }
}

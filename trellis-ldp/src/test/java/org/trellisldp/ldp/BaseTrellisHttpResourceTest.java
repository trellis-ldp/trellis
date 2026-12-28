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

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.time.Instant.MAX;
import static java.time.Instant.ofEpochSecond;
import static java.util.Collections.emptySortedSet;
import static java.util.Collections.singleton;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.vocabulary.Trellis.PreferAccessControl;
import static org.trellisldp.vocabulary.Trellis.PreferAudit;
import static org.trellisldp.vocabulary.Trellis.PreferUserManaged;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.Quad;
import org.glassfish.jersey.client.ClientConfig;
import org.glassfish.jersey.client.HttpUrlConnectorProvider;
import org.glassfish.jersey.test.JerseyTest;
import org.glassfish.jersey.test.TestProperties;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.IOService;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.NotificationService;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.http.DefaultTimemapGenerator;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.WebSubHeaderFilter;
import org.trellisldp.jena.JenaIOService;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;

import tools.jackson.databind.ObjectMapper;

abstract class BaseTrellisHttpResourceTest extends JerseyTest {

    static final int TIMESTAMP = 1496262729;
    static final Instant time = ofEpochSecond(TIMESTAMP);
    static final ObjectMapper MAPPER = new ObjectMapper();
    static final String RANDOM_VALUE = "randomValue";
    static final String RESOURCE_PATH = "resource";
    static final String RESOURCE_WITH_SPACE_PATH = "resource%20path";
    static final String CHILD_PATH = RESOURCE_PATH + "/child";
    static final String BINARY_PATH = "binary";
    static final String NON_EXISTENT_PATH = "nonexistent";
    static final String DELETED_PATH = "deleted";
    static final String NEW_RESOURCE = RESOURCE_PATH + "/newresource";
    static final Node identifier = createURI(TRELLIS_DATA_PREFIX + RESOURCE_PATH);
    static final Node identifierWithSpace = createURI(TRELLIS_DATA_PREFIX + RESOURCE_WITH_SPACE_PATH);
    static final Node root = createURI(TRELLIS_DATA_PREFIX);
    static final Node binaryIdentifier = createURI(TRELLIS_DATA_PREFIX + BINARY_PATH);
    static final Node binaryInternalIdentifier = createURI("file:///some/file");
    static final Node newresourceIdentifier = createURI(TRELLIS_DATA_PREFIX + NEW_RESOURCE);
    static final Node childIdentifier = createURI(TRELLIS_DATA_PREFIX + CHILD_PATH);
    static final String HUB = "http://hub.example.org/";

    private static final IOService ioService = JenaIOService.newJenaIOService();
    private static final AuditService auditService = new AuditService() { };
    private static final String USER_DELETED_PATH = "userdeleted";
    private static final String BINARY_MIME_TYPE = "text/plain";
    private static final Node deletedIdentifier = createURI(TRELLIS_DATA_PREFIX + DELETED_PATH);
    private static final Node userDeletedIdentifier = createURI(TRELLIS_DATA_PREFIX + USER_DELETED_PATH);
    private static final Set<Node> allInteractionModels = new HashSet<>(List.of(LDP.Resource, LDP.RDFSource,
            LDP.NonRDFSource, LDP.Container, LDP.BasicContainer, LDP.DirectContainer, LDP.IndirectContainer));
    private static final Node nonexistentIdentifier = createURI(TRELLIS_DATA_PREFIX + NON_EXISTENT_PATH);
    private static final String BASE_URL = "http://example.org/";
    private static final BinaryMetadata testBinary = BinaryMetadata.builder(binaryInternalIdentifier)
            .mimeType(BINARY_MIME_TYPE).build();

    @Mock
    protected ServiceBundler mockBundler;

    @Mock
    protected MementoService mockMementoService;

    @Mock
    protected ResourceService mockResourceService;

    @Mock
    protected BinaryService mockBinaryService;

    @Mock
    protected Binary mockBinary;

    @Mock
    protected NotificationService mockNotificationService;

    @Mock
    protected Resource mockResource, mockVersionedResource, mockBinaryResource, mockBinaryVersionedResource,
              mockRootResource, mockResourceWithSpace;

    @Mock
    protected InputStream mockInputStream;

    String getBaseUrl() {
        return BASE_URL;
    }

    /**
     * Run the test container on a free port that is chosen now.
     *
     * <p>Call this from {@code configure()} when the configuration needs the container's base URI, which is not
     * known before the container starts when it listens on any free port.
     */
    protected void useFreePort() {
        try (final ServerSocket socket = new ServerSocket(0)) {
            forceSet(TestProperties.CONTAINER_PORT, Integer.toString(socket.getLocalPort()));
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @BeforeAll
    void initialize() throws Exception {
        super.setUp();
    }

    @Override
    protected void configureClient(final ClientConfig config) {
        config.property(HttpUrlConnectorProvider.SET_METHOD_WORKAROUND, true);
    }

    @AfterAll
    void cleanup() throws Exception {
        super.tearDown();
    }

    @BeforeEach
    void setUpMocks() {
        System.setProperty(WebSubHeaderFilter.CONFIG_HTTP_WEB_SUB_HUB, HUB);
        setUpBundler();
        setUpResourceService();
        setUpMementoService();
        setUpBinaryService();
        setUpResources();
    }

    @AfterEach
    void cleanUpProperties() {
        System.clearProperty(WebSubHeaderFilter.CONFIG_HTTP_WEB_SUB_HUB);
    }

    private void setUpBundler() {
        when(mockBundler.getResourceService()).thenReturn(mockResourceService);
        when(mockBundler.getIOService()).thenReturn(ioService);
        when(mockBundler.getBinaryService()).thenReturn(mockBinaryService);
        when(mockBundler.getMementoService()).thenReturn(mockMementoService);
        when(mockBundler.getAuditService()).thenReturn(auditService);
        when(mockBundler.getNotificationService()).thenReturn(mockNotificationService);
        when(mockBundler.getConstraintServices()).thenReturn(List.of(new LdpConstraintService()));
        when(mockBundler.getTimemapGenerator()).thenReturn(new DefaultTimemapGenerator());
    }

    private void setUpResourceService() {
        doAnswer(inv -> mockResource).when(mockResourceService).get(identifier);
        doAnswer(inv -> mockResourceWithSpace).when(mockResourceService).get(identifierWithSpace);
        doAnswer(inv -> MISSING_RESOURCE).when(mockResourceService)
            .get(createURI(TRELLIS_DATA_PREFIX + RESOURCE_WITH_SPACE_PATH + "/" + RANDOM_VALUE));
        doAnswer(inv -> mockResource).when(mockResourceService).get(createURI(TRELLIS_DATA_PREFIX + "resource"));
        doAnswer(inv -> mockRootResource).when(mockResourceService).get(root);
        doAnswer(inv -> MISSING_RESOURCE).when(mockResourceService).get(childIdentifier);
        when(mockResourceService.supportedInteractionModels()).thenReturn(allInteractionModels);
        doAnswer(inv -> MISSING_RESOURCE).when(mockResourceService).get(newresourceIdentifier);
        doAnswer(inv -> mockBinaryResource).when(mockResourceService).get(binaryIdentifier);
        doAnswer(inv -> MISSING_RESOURCE).when(mockResourceService).get(nonexistentIdentifier);
        doAnswer(inv -> DELETED_RESOURCE).when(mockResourceService).get(deletedIdentifier);
        doAnswer(inv -> DELETED_RESOURCE).when(mockResourceService).get(userDeletedIdentifier);
        when(mockResourceService.generateIdentifier()).thenReturn(RANDOM_VALUE);
        when(mockResourceService.unskolemize(any(Node.class))).thenCallRealMethod();
        when(mockResourceService.toInternal(any(Node.class), any())).thenCallRealMethod();
        when(mockResourceService.toExternal(any(Node.class), any())).thenCallRealMethod();
        when(mockResourceService.skolemize(any(Node.class))).thenCallRealMethod();
        when(mockResource.stream()).thenAnswer(inv -> Stream.of(
                Quad.create(PreferUserManaged, identifier, DC.title, createLiteralString("A title")),
                Quad.create(PreferAudit, identifier, DC.created,
                    createLiteralDT("2017-04-01T10:15:00Z", XSDDatatype.XSDdateTime)),
                Quad.create(PreferAccessControl, identifier, type, ACL.Authorization),
                Quad.create(PreferAccessControl, identifier, ACL.mode, ACL.Control)));
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());
        doCallRealMethod().when(mockResource).stream(anyCollection());
    }

    private void setUpMementoService() {
        when(mockMementoService.get(any(Node.class), any(Instant.class)))
            .thenAnswer(inv -> mockVersionedResource);
        when(mockMementoService.get(eq(identifierWithSpace), any(Instant.class)))
            .thenAnswer(inv -> MISSING_RESOURCE);
        when(mockMementoService.get(eq(childIdentifier), any(Instant.class)))
            .thenAnswer(inv -> MISSING_RESOURCE);
        when(mockMementoService.get(eq(nonexistentIdentifier), any(Instant.class)))
            .thenAnswer(inv -> MISSING_RESOURCE);
        when(mockMementoService.get(eq(deletedIdentifier), any(Instant.class)))
            .thenAnswer(inv -> MISSING_RESOURCE);
        when(mockMementoService.get(eq(userDeletedIdentifier), any(Instant.class)))
            .thenAnswer(inv -> DELETED_RESOURCE);
        when(mockMementoService.get(createURI(TRELLIS_DATA_PREFIX + RANDOM_VALUE), MAX))
            .thenAnswer(inv -> MISSING_RESOURCE);
        when(mockMementoService.get(eq(binaryIdentifier), any(Instant.class)))
            .thenReturn(mockBinaryVersionedResource);

        when(mockMementoService.mementos(any(Node.class))).thenReturn(emptySortedSet());
        when(mockMementoService.mementos(identifier))
                .thenReturn(new TreeSet<>(List.of(
                    ofEpochSecond(TIMESTAMP - 2000), ofEpochSecond(TIMESTAMP - 1000), time)));
        when(mockMementoService.mementos(binaryIdentifier)).thenReturn(new TreeSet<>(List.of(
                ofEpochSecond(TIMESTAMP - 2000), ofEpochSecond(TIMESTAMP - 1000), time)));
        when(mockMementoService.mementos(deletedIdentifier)).thenReturn(emptySortedSet());
        when(mockMementoService.mementos(userDeletedIdentifier)).thenReturn(emptySortedSet());
        doCallRealMethod().when(mockMementoService).put(any(ResourceService.class), any(Node.class));
    }

    private void setUpBinaryService() {
        when(mockBinaryService.get(binaryInternalIdentifier)).thenAnswer(inv -> mockBinary);
        when(mockBinary.getContent(3, 10))
                        .thenReturn(new ByteArrayInputStream("e input".getBytes(UTF_8)));
        when(mockBinary.getContent())
                        .thenReturn(new ByteArrayInputStream("Some input stream".getBytes(UTF_8)));
        when(mockBinary.size()).thenReturn(17L);
        doAnswer(inv -> {
            ((InputStream) inv.getArguments()[1]).readAllBytes();
            return null;
        }).when(mockBinaryService).setContent(any(BinaryMetadata.class), any(InputStream.class));
        when(mockBinaryService.generateIdentifier(any(Node.class))).thenReturn(RANDOM_VALUE);
    }

    private void setUpResources() {
        when(mockVersionedResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockVersionedResource.getModified()).thenReturn(time);
        when(mockVersionedResource.getBinaryMetadata()).thenReturn(empty());
        when(mockVersionedResource.getIdentifier()).thenReturn(identifier);
        doCallRealMethod().when(mockVersionedResource).getRevision();
        doCallRealMethod().when(mockVersionedResource).hasMetadata(any());

        when(mockBinaryVersionedResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockBinaryVersionedResource.getModified()).thenReturn(time);
        when(mockBinaryVersionedResource.getBinaryMetadata()).thenReturn(of(testBinary));
        when(mockBinaryVersionedResource.getIdentifier()).thenReturn(binaryIdentifier);
        doCallRealMethod().when(mockBinaryVersionedResource).getRevision();
        doCallRealMethod().when(mockBinaryVersionedResource).hasMetadata(any());

        when(mockBinaryResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockBinaryResource.getModified()).thenReturn(time);
        when(mockBinaryResource.getBinaryMetadata()).thenReturn(of(testBinary));
        when(mockBinaryResource.getIdentifier()).thenReturn(binaryIdentifier);
        doCallRealMethod().when(mockBinaryResource).getRevision();
        doCallRealMethod().when(mockBinaryResource).hasMetadata(any());

        when(mockResourceWithSpace.getContainer()).thenReturn(of(root));
        when(mockResourceWithSpace.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockResourceWithSpace.getModified()).thenReturn(time);
        when(mockResourceWithSpace.getBinaryMetadata()).thenReturn(empty());
        when(mockResourceWithSpace.getIdentifier()).thenReturn(identifierWithSpace);
        doCallRealMethod().when(mockResourceWithSpace).getRevision();
        doCallRealMethod().when(mockResourceWithSpace).hasMetadata(any());

        when(mockResource.getContainer()).thenReturn(of(root));
        when(mockResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockResource.getModified()).thenReturn(time);
        when(mockResource.getBinaryMetadata()).thenReturn(empty());
        when(mockResource.getIdentifier()).thenReturn(identifier);
        doCallRealMethod().when(mockResource).getRevision();
        doCallRealMethod().when(mockResource).hasMetadata(any());

        when(mockRootResource.getInteractionModel()).thenReturn(LDP.BasicContainer);
        when(mockRootResource.getModified()).thenReturn(time);
        when(mockRootResource.getBinaryMetadata()).thenReturn(empty());
        when(mockRootResource.getIdentifier()).thenReturn(root);
        when(mockRootResource.getMetadataGraphNames()).thenReturn(singleton(PreferAccessControl));
        doCallRealMethod().when(mockRootResource).hasMetadata(any());
        doCallRealMethod().when(mockRootResource).getRevision();
    }
}

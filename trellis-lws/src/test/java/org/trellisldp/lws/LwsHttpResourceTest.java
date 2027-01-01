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

import static jakarta.ws.rs.core.HttpHeaders.ACCEPT;
import static jakarta.ws.rs.core.HttpHeaders.ALLOW;
import static jakarta.ws.rs.core.HttpHeaders.IF_MATCH;
import static jakarta.ws.rs.core.HttpHeaders.IF_NONE_MATCH;
import static jakarta.ws.rs.core.HttpHeaders.IF_UNMODIFIED_SINCE;
import static jakarta.ws.rs.core.HttpHeaders.LINK;
import static jakarta.ws.rs.core.HttpHeaders.VARY;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralLang;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.openMocks;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_BNODE_PREFIX;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.http.HttpConstants.ACCEPT_DATETIME;
import static org.trellisldp.http.HttpConstants.ACCEPT_PATCH;
import static org.trellisldp.http.HttpConstants.ACCEPT_POST;
import static org.trellisldp.http.HttpConstants.ACCEPT_RANGES;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_VERSIONING;
import static org.trellisldp.http.HttpConstants.MEMENTO_DATETIME;
import static org.trellisldp.http.HttpConstants.PREFER;
import static org.trellisldp.http.HttpConstants.PREFERENCE_APPLIED;
import static org.trellisldp.http.HttpConstants.RANGE;
import static org.trellisldp.lws.LwsAddressing.Tenancy.MULTI;
import static org.trellisldp.lws.LwsAddressing.Tenancy.SINGLE;

import jakarta.enterprise.event.Event;
import jakarta.inject.Singleton;
import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.GraphMemFactory;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.vocabulary.RDF;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.glassfish.hk2.api.TypeLiteral;
import org.glassfish.hk2.utilities.binding.AbstractBinder;
import org.glassfish.jersey.client.ClientConfig;
import org.glassfish.jersey.client.ClientProperties;
import org.glassfish.jersey.client.HttpUrlConnectorProvider;
import org.glassfish.jersey.server.ResourceConfig;
import org.glassfish.jersey.test.JerseyTest;
import org.glassfish.jersey.test.TestProperties;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.stubbing.Answer;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.ConstraintService;
import org.trellisldp.api.ConstraintViolation;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.IOService;
import org.trellisldp.api.Linkset;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Notification;
import org.trellisldp.api.NotificationService;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.DefaultTimemapGenerator;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.TrellisRequest;
import org.trellisldp.http.TrellisRoles;
import org.trellisldp.http.WebApplicationExceptionMapper;
import org.trellisldp.jena.JenaIOService;
import org.trellisldp.test.InMemoryDeletionJobService;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LwsHttpResourceTest extends JerseyTest {

    private static final Pattern LINK_PATTERN = Pattern.compile("<([^>]*)>[^<]*?;\\s*rel=\"([^\"]*)\"");
    private static final String STORAGE_LINK = "https://www.w3.org/ns/lws#storage";
    private static final String LWS_CONTAINER = "https://www.w3.org/ns/lws#Container";
    private static final String LWS_DATA_RESOURCE = "https://www.w3.org/ns/lws#DataResource";
    private static final String ROOT = "storage/";
    private static final String CONTAINER = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c01";
    private static final String DOCUMENT = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c02";
    private static final String BINARY = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c03";
    private static final String MISSING = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c04";
    private static final String DELETED = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c05";
    private static final String FAILING = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c06";
    private static final String EMPTY = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c07";
    private static final String UUID_PATTERN = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final String PAGE = "/pages/0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c02";
    private static final String TURTLE = "text/turtle";
    private static final String LINKSET_JSON = "application/linkset+json";
    private static final String JSON_PATCH = "application/json-patch+json";
    private static final String JSON_LD = "application/ld+json";
    private static final String LWS_CONTEXT = "https://www.w3.org/ns/lws/v1";
    private static final String LISTING_TYPE = JSON_LD + "; profile=\"" + LWS_CONTEXT + "\"";
    private static final String N_TRIPLES = "application/n-triples";
    private static final String LWS_PROFILE = "; profile=\"" + LWS_CONTEXT + "\"";
    private static final String SPARQL_UPDATE = "application/sparql-update";
    private static final String NEW_TITLE = "<> <http://purl.org/dc/terms/title> \"New title\" .";
    private static final String UPDATE_TITLE = "DELETE WHERE { <> <http://purl.org/dc/terms/title> ?t } ; "
        + "INSERT DATA { " + NEW_TITLE + " }";
    private static final String CONTENT = "Some binary data";
    private static final Instant MODIFIED = Instant.ofEpochSecond(1496262729);
    private static final Instant FIRST_VERSION = Instant.ofEpochSecond(1496262000);
    private static final String FIRST_PATH = "/versions/1496262000";
    private static final String LAST_PATH = "/versions/1496262729";
    private static final Node EXTENSION_GRAPH = createURI("http://example.com/Extension");
    private static final Node BINARY_ID = createURI("file:///binary");
    // The spaces and the prefix show that the server does not parse this and write it again
    private static final String DOCUMENT_CONTENT = "@prefix dc:  <http://purl.org/dc/terms/> .\n"
        + "<>  dc:title  \"Inside\" .";
    private static final Node DOCUMENT_ID = createURI("file:///document");
    private static final BinaryMetadata DOCUMENT_METADATA = BinaryMetadata.builder(DOCUMENT_ID).mimeType(TURTLE)
        .build();
    private static final Node OTHER_AGENT = createURI("https://example.com/agent");
    private static final Node TITLE = createLiteralString("A title");
    private static final int MAX_LENGTH = 100;

    // The content of the last resource that was created or replaced
    private final Set<Quad> stored = new HashSet<>();

    // The last content that was given to the binary service
    private String storedContent;

    // The members of each container, in order
    private final Map<Node, List<ContainerMember>> members = new HashMap<>();

    private final ContainerPages pages = new ContainerPages(2);

    private final ListingReader listings = new ListingReader();


    private final ExposedProperties exposedProperties = new ExposedProperties(
            List.of(DC.title.getURI(), DC.relation.getURI()), MAX_LENGTH);

    // The properties of the members
    private final List<Triple> properties = new ArrayList<>();

    private final IOService ioService = JenaIOService.newJenaIOService();

    @Mock
    private ServiceBundler bundler;

    @Mock
    private ResourceService resourceService;

    @Mock
    private BinaryService binaryService;

    @Mock
    private Binary binary;

    @Mock
    private AuditService auditService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private MementoService mementoService;

    @Mock
    private ConstraintService constraintService;

    @Mock
    private DeletionJobService jobService;

    @Mock
    private Event<DeletionJob> jobEvents;

    // The jobs that the service has stored
    private DeletionJobService jobs;

    @Override
    protected Application configure() {
        openMocks(this);
        try (final ServerSocket socket = new ServerSocket(0)) {
            forceSet(TestProperties.CONTAINER_PORT, Integer.toString(socket.getLocalPort()));
        } catch (final IOException ex) {
            throw new IllegalStateException(ex);
        }
        // Without a trailing slash, which is how people often write a base URL
        final String baseUri = getBaseUri().toString();
        System.setProperty(CONFIG_HTTP_BASE_URL, baseUri.substring(0, baseUri.length() - 1));

        final ResourceConfig config = new ResourceConfig();
        config.register(LwsHttpResource.class);
        config.register(new WebApplicationExceptionMapper());
        config.register(new AbstractBinder() {
            @Override
            protected void configure() {
                bind(bundler).to(ServiceBundler.class);
                bind(new LwsAddressing(SINGLE, "storage", Map.of("ext", EXTENSION_GRAPH))).to(LwsAddressing.class);
                bind(resourceService).to(ResourceService.class);
                bind(binaryService).to(BinaryService.class);
                bind(auditService).to(AuditService.class);
                bind(notificationService).to(NotificationService.class);
                bind(mementoService).to(MementoService.class);
                bind(ioService).to(IOService.class);
                pages.resourceService = resourceService;
                bind(pages).to(ContainerPages.class);
                exposedProperties.resourceService = resourceService;
                bind(exposedProperties).to(ExposedProperties.class);
                listings.resourceService = resourceService;
                listings.pages = pages;
                listings.exposedProperties = exposedProperties;
                bind(listings).to(ListingReader.class);
                bind(jobService).to(DeletionJobService.class);
                bind(jobEvents).to(new TypeLiteral<Event<DeletionJob>>() { });
                bindAsContract(OperationHandler.class).in(Singleton.class);
                bindAsContract(ChangeRecorder.class).in(Singleton.class);
                bindAsContract(GetHandler.class).in(Singleton.class);
                bindAsContract(PostHandler.class).in(Singleton.class);
                bindAsContract(UpdateHandler.class).in(Singleton.class);
                bindAsContract(DeleteHandler.class).in(Singleton.class);
            }
        });
        return config;
    }

    @Override
    protected void configureClient(final ClientConfig config) {
        // The default client does not support PATCH requests
        config.property(HttpUrlConnectorProvider.SET_METHOD_WORKAROUND, true);
    }

    @BeforeAll
    void startServer() throws Exception {
        super.setUp();
    }

    @AfterAll
    void stopServer() throws Exception {
        super.tearDown();
        System.clearProperty(CONFIG_HTTP_BASE_URL);
    }

    @BeforeEach
    void setUpServices() {
        reset(resourceService, binaryService, binary, auditService, notificationService, constraintService,
                mementoService, jobService, jobEvents);
        jobs = new InMemoryDeletionJobService();
        when(jobService.create(any(), any(), any(), any(), any())).thenAnswer(inv ->
                jobs.create(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3),
                    inv.getArgument(4)));
        when(jobService.get(any())).thenAnswer(inv -> jobs.get(inv.getArgument(0)));
        when(bundler.getResourceService()).thenReturn(resourceService);
        when(bundler.getBinaryService()).thenReturn(binaryService);
        when(bundler.getMementoService()).thenReturn(mementoService);
        when(bundler.getTimemapGenerator()).thenReturn(new DefaultTimemapGenerator());
        when(bundler.getIOService()).thenReturn(ioService);
        when(bundler.getConstraintServices()).thenAnswer(inv -> List.of(constraintService));
        when(auditService.creation(any(), any())).thenAnswer(inv -> audit(inv.getArgument(0)));
        when(auditService.update(any(), any())).thenAnswer(inv -> audit(inv.getArgument(0)));
        when(auditService.deletion(any(), any())).thenAnswer(inv -> audit(inv.getArgument(0)));
        when(constraintService.constrainedBy(any(), any(), any())).thenAnswer(inv -> Stream.empty());

        when(resourceService.getResourceIdentifier(any(), any())).thenCallRealMethod();
        when(resourceService.toExternal(any(), any())).thenCallRealMethod();
        when(resourceService.toInternal(any(), any())).thenCallRealMethod();
        when(resourceService.skolemize(any())).thenCallRealMethod();
        when(resourceService.unskolemize(any())).thenCallRealMethod();
        when(resourceService.get(any())).thenAnswer(inv -> MISSING_RESOURCE);

        members.clear();
        setMembers("storage", CONTAINER, DOCUMENT);
        setMembers(CONTAINER, BINARY);
        when(resourceService.getMembers(any(), any(), anyInt())).thenAnswer(inv -> {
            final Node after = inv.getArgument(1);
            return members.getOrDefault(inv.<Node>getArgument(0), List.of()).stream()
                .filter(member -> after == null || member.identifier().getURI().compareTo(after.getURI()) > 0)
                .limit(inv.<Integer>getArgument(2)).toList();
        });
        properties.clear();
        when(resourceService.getProperties(any(), any())).thenAnswer(inv -> properties.stream()
                .filter(triple -> inv.<Collection<Node>>getArgument(0).contains(triple.getSubject()))
                .filter(triple -> inv.<Collection<Node>>getArgument(1).contains(triple.getPredicate())).toList());
        when(resourceService.countMembers(any())).thenAnswer(inv ->
                (long) members.getOrDefault(inv.<Node>getArgument(0), List.of()).size());

        stored.clear();
        storedContent = null;
        final Answer<Void> store = inv -> {
            inv.<DatasetGraph>getArgument(1).find().forEachRemaining(stored::add);
            return null;
        };
        doAnswer(store).when(resourceService).create(any(), any());
        doAnswer(store).when(resourceService).replace(any(), any());

        // The storage layer adds a slash to the identifiers of containers
        final Node root = id("storage");
        add("storage", LDP.BasicContainer, List.of(
                Quad.create(Trellis.PreferServerManaged, id(ROOT), RDF.type.asNode(), LDP.BasicContainer),
                Quad.create(LDP.PreferContainment, id(ROOT), LDP.contains, id(CONTAINER + "/")),
                Quad.create(LDP.PreferContainment, root, LDP.contains, id(DOCUMENT)),
                Quad.create(Trellis.PreferAccessControl, root, ACL.mode, ACL.Read)));
        final Resource container = add(CONTAINER, LDP.BasicContainer, List.of(
                Quad.create(Trellis.PreferServerManaged, id(CONTAINER + "/"), RDF.type.asNode(), LDP.BasicContainer),
                Quad.create(LDP.PreferContainment, id(CONTAINER + "/"), LDP.contains, id(BINARY)),
                Quad.create(Trellis.PreferUserManaged, id(CONTAINER), DC.title, TITLE),
                Quad.create(Trellis.PreferUserManaged, id(CONTAINER), DC.relation, id(CONTAINER + "/"))));
        when(container.getContainer()).thenReturn(Optional.of(id("storage")));
        final Resource document = add(DOCUMENT, LDP.NonRDFSource, List.of(
                Quad.create(Trellis.PreferServerManaged, id(DOCUMENT), RDF.type.asNode(), LDP.NonRDFSource),
                Quad.create(Trellis.PreferUserManaged, id(DOCUMENT), DC.title, TITLE),
                Quad.create(Trellis.PreferAudit, id(DOCUMENT), DC.creator, id("agent")),
                Quad.create(Trellis.PreferAccessControl, id(DOCUMENT), ACL.mode, ACL.Read),
                Quad.create(EXTENSION_GRAPH, id(DOCUMENT), DC.subject, TITLE)));
        when(document.getBinaryMetadata()).thenReturn(Optional.of(DOCUMENT_METADATA));
        when(document.getMetadataGraphNames())
            .thenReturn(Set.of(Trellis.PreferAudit, Trellis.PreferAccessControl, EXTENSION_GRAPH));
        when(document.getContainer()).thenReturn(Optional.of(id("storage")));
        final Resource data = add(BINARY, LDP.NonRDFSource, List.of(
                Quad.create(Trellis.PreferUserManaged, id(BINARY), DC.title, TITLE)));
        when(data.getBinaryMetadata())
            .thenReturn(Optional.of(BinaryMetadata.builder(BINARY_ID).mimeType("text/plain").build()));
        when(resourceService.get(id(DELETED))).thenAnswer(inv -> DELETED_RESOURCE);
        when(resourceService.get(id(FAILING))).thenThrow(new TrellisRuntimeException("Expected"));

        when(data.getContainer()).thenReturn(Optional.of(id(CONTAINER)));
        final Resource emptyContainer = add(EMPTY, LDP.BasicContainer, List.of());
        when(emptyContainer.getContainer()).thenReturn(Optional.of(id("storage")));

        when(binaryService.generateIdentifier(any())).thenReturn("file:///new");
        doAnswer(inv -> {
            storedContent = new String(inv.<InputStream>getArgument(1).readAllBytes(), UTF_8);
            return null;
        }).when(binaryService).setContent(any(), any());
        final Binary documentContent = mock(Binary.class);
        when(binaryService.get(DOCUMENT_ID)).thenReturn(documentContent);
        when(documentContent.getContent()).thenAnswer(inv ->
                new ByteArrayInputStream(DOCUMENT_CONTENT.getBytes(UTF_8)));
        when(binaryService.get(BINARY_ID)).thenReturn(binary);
        when(binary.size()).thenReturn((long) CONTENT.length());
        when(binary.getContent()).thenAnswer(inv -> new ByteArrayInputStream(CONTENT.getBytes(UTF_8)));
        when(binary.getContent(5, 10)).thenAnswer(inv -> new ByteArrayInputStream("binary".getBytes(UTF_8)));
    }

    @AfterEach
    void turnOffVersions() {
        System.clearProperty(CONFIG_HTTP_VERSIONING);
    }

    private void setMembers(final String container, final String... paths) {
        members.put(id(container), Stream.of(paths).map(path ->
                    new ContainerMember(id(path), LDP.NonRDFSource, MODIFIED, Optional.of(DOCUMENT_METADATA)))
                .toList());
    }

    private void addProperties() {
        properties.addAll(List.of(
                    Triple.create(id(DOCUMENT), DC.title, TITLE),
                    Triple.create(id(DOCUMENT), DC.title, createLiteralLang("Un titre", "fr")),
                    Triple.create(id(DOCUMENT), DC.title, createLiteralDT("007", XSDDatatype.XSDinteger)),
                    Triple.create(id(DOCUMENT), DC.title, createURI(TRELLIS_BNODE_PREFIX + "1")),
                    Triple.create(id(DOCUMENT), DC.relation, id(BINARY)),
                    Triple.create(id(DOCUMENT), DC.subject, TITLE),
                    Triple.create(id(EMPTY), DC.title, TITLE)));
    }

    private void setDetailedMembers(final Instant modified, final long size) {
        final BinaryMetadata metadata = BinaryMetadata.builder(BINARY_ID).mimeType("text/plain").size(size).build();
        members.put(id("storage"), List.of(
                    new ContainerMember(id(DOCUMENT), LDP.NonRDFSource, MODIFIED, Optional.of(DOCUMENT_METADATA)),
                    new ContainerMember(id(BINARY), LDP.NonRDFSource, modified, Optional.of(metadata))));
    }

    private Resource add(final String path, final Node model, final List<Quad> quads) {
        final Resource resource = newResource(path, model, MODIFIED, quads);
        when(resourceService.get(id(path))).thenAnswer(inv -> resource);
        return resource;
    }

    private static Resource newResource(final String path, final Node model, final Instant modified,
            final List<Quad> quads) {
        final Resource resource = mock(Resource.class);
        when(resource.getIdentifier()).thenReturn(id(path));
        when(resource.getInteractionModel()).thenReturn(model);
        when(resource.getModified()).thenReturn(modified);
        when(resource.getBinaryMetadata()).thenReturn(Optional.empty());
        when(resource.getRevision()).thenCallRealMethod();
        when(resource.stream()).thenAnswer(inv -> quads.stream());
        when(resource.stream(any(Node.class))).thenCallRealMethod();
        when(resource.stream(anyCollection())).thenCallRealMethod();
        return resource;
    }

    @Test
    void testRootContainer() {
        try (final Response res = request(ROOT).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(MediaType.valueOf(LISTING_TYPE), res.getMediaType());
            assertEquals("GET,HEAD,OPTIONS,POST", res.getHeaderString(ALLOW));
            assertAcceptPost(res);
            assertEquals(MODIFIED, res.getLastModified().toInstant());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertNotNull(res.getEntityTag());
            assertFalse(res.getEntityTag().isWeak());
            assertEquals(Set.of(uri(ROOT + "description")), links(res, "describedby"));
            assertContainerTypes(res);
            assertEquals(Set.of(uri("")), links(res, STORAGE_LINK));
            assertEquals(Set.of(uri(ROOT + "linkset")), links(res, "linkset"));
            assertEquals(Set.of("describedby", "linkset", STORAGE_LINK, "type"),
                    res.getLinks().stream().map(l -> l.getRel()).collect(Collectors.toSet()));
            final Set<Triple> triples = triples(res, ROOT);
            assertTrue(triples.contains(Triple.create(url(ROOT), RDF.type.asNode(), LDP.BasicContainer)));
            assertEquals(Set.of(url(CONTAINER), url(DOCUMENT)), membersOf(triples, ROOT));
        }
    }

    @ParameterizedTest
    @CsvSource({CONTAINER + "," + ROOT, DOCUMENT + "," + ROOT, BINARY + "," + CONTAINER})
    void testParentLink(final String path, final String parent) {
        try (final Response res = request(path).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(uri(parent)), links(res, "up"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", CONTAINER, DOCUMENT, BINARY, CONTAINER + "/description", DOCUMENT + "/ext",
        DOCUMENT + "/timemap", DOCUMENT + FIRST_PATH})
    void testStorageLink(final String path) {
        turnOnVersions();
        addVersions(DOCUMENT, LDP.NonRDFSource);
        try (final Response get = request(path).get(); final Response head = request(path).head()) {
            assertEquals(200, get.getStatus());
            assertEquals(200, head.getStatus());
            assertEquals(Set.of(uri("")), links(get, STORAGE_LINK));
            assertEquals(Set.of(uri("")), links(head, STORAGE_LINK));
        }
    }

    @Test
    void testContainer() {
        try (final Response res = request(CONTAINER).get()) {
            assertEquals(200, res.getStatus());
            final Set<Triple> triples = triples(res, CONTAINER);
            assertTrue(triples.contains(Triple.create(url(CONTAINER), RDF.type.asNode(), LDP.BasicContainer)));
            assertEquals(Set.of(url(BINARY)), membersOf(triples, CONTAINER));
            // The RDF from the client is only in the description
            assertTrue(triples.stream().noneMatch(t -> t.getPredicate().equals(DC.title)));
        }
    }

    @Test
    void testContainerDescription() {
        try (final Response res = request(CONTAINER + "/description").get()) {
            assertEquals(200, res.getStatus());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals(Set.of(uri(CONTAINER)), links(res, "describes"));
            assertTrue(links(res, "describedby").isEmpty());
            assertEquals(Set.of(LDP.Resource.getURI()), links(res, "type"));
            // The slash is only removed from the triples that the server generates
            assertEquals(Set.of(
                        Triple.create(url(CONTAINER), DC.title, TITLE),
                        Triple.create(url(CONTAINER), DC.relation, url(CONTAINER + "/"))), triples(res, CONTAINER));
        }
    }

    @Test
    void testEmptyDescription() {
        try (final Response res = request(ROOT + "description").get()) {
            assertEquals(200, res.getStatus());
            assertTrue(triples(res, ROOT).isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"*/*", TURTLE, "text/*, application/ld+json"})
    void testDocument(final String accept) {
        try (final Response res = request(DOCUMENT).header(ACCEPT, accept).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(TURTLE, res.getMediaType().toString());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals(Set.of(uri(DOCUMENT + "/description")), links(res, "describedby"));
            assertEquals(Set.of(LWS_DATA_RESOURCE, LDP.Resource.getURI()), links(res, "type"));
            assertEquals(DOCUMENT_CONTENT, res.readEntity(String.class));
        }
        try (final Response res = request(DOCUMENT + "/description").get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(uri(DOCUMENT)), links(res, "describes"));
            assertEquals(Set.of(Triple.create(url(DOCUMENT), DC.title, TITLE)), triples(res, DOCUMENT));
        }
    }

    @ParameterizedTest
    @CsvSource({CONTAINER + ",Container", DOCUMENT + ",DataResource", BINARY + ",DataResource", ROOT + ",Container"})
    void testLinkset(final String path, final String type) {
        final boolean root = ROOT.equals(path);
        final String url = root ? path : path + "/";
        final JsonArrayBuilder types = Json.createArrayBuilder().add(href("https://www.w3.org/ns/lws#" + type))
            .add(href(LDP.Resource.getURI()));
        if ("Container".equals(type)) {
            types.add(href(LDP.Container.getURI())).add(href(LDP.BasicContainer.getURI()));
        }
        final JsonObjectBuilder expected = Json.createObjectBuilder().add("anchor", uri(path))
            .add("linkset", Json.createArrayBuilder().add(href(uri(url + "linkset")).add("type", LINKSET_JSON)))
            .add("describedby", Json.createArrayBuilder().add(href(uri(url + "description"))))
            .add(STORAGE_LINK, Json.createArrayBuilder().add(href(uri(""))));
        if (!root) {
            final String parent = BINARY.equals(path) ? CONTAINER : ROOT;
            expected.add("up", Json.createArrayBuilder().add(href(uri(parent))));
        }
        final JsonObject links;
        try (final Response res = request(url + "linkset").get()) {
            assertEquals(200, res.getStatus());
            assertEquals(LINKSET_JSON, res.getMediaType().toString());
            assertEquals("GET,HEAD,OPTIONS,PUT,PATCH", res.getHeaderString(ALLOW));
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals(Set.of(uri("")), links(res, STORAGE_LINK));
            assertEquals(Set.of(LDP.Resource.getURI()), links(res, "type"));
            final JsonObject json = json(res);
            assertEquals(Set.of("linkset"), json.keySet());
            assertEquals(1, json.getJsonArray("linkset").size());
            links = json.getJsonArray("linkset").getJsonObject(0);
        }
        // The order of the types has no meaning
        assertEquals(Set.copyOf(types.build()), Set.copyOf(links.getJsonArray("type")));
        assertEquals(expected.build(), Json.createObjectBuilder(links).remove("type").build());

        // The Link headers of the resource have the same links
        try (final Response res = request(path).head()) {
            assertEquals(200, res.getStatus());
            links.keySet().stream().filter(rel -> !"anchor".equals(rel)).forEach(rel ->
                    assertEquals(links.getJsonArray(rel).getValuesAs(JsonObject.class).stream()
                            .map(target -> target.getString("href")).collect(Collectors.toSet()), links(res, rel)));
            assertEquals(links.keySet().size() - 1,
                    res.getLinks().stream().map(l -> l.getRel()).distinct().count());
            assertEquals(LINKSET_JSON, res.getLink("linkset").getType());
        }
    }

    @Test
    void testLinksetConditions() {
        final String path = DOCUMENT + "/linkset";
        final String etag;
        try (final Response res = request(path).head()) {
            assertEquals(200, res.getStatus());
            assertEquals(LINKSET_JSON, res.getMediaType().toString());
            assertFalse(res.hasEntity());
            etag = res.getHeaderString("ETag");
        }
        try (final Response res = request(DOCUMENT).head()) {
            assertNotEquals(etag, res.getHeaderString("ETag"));
        }
        try (final Response res = request(path).header(IF_NONE_MATCH, etag).get()) {
            assertEquals(304, res.getStatus());
        }
        try (final Response res = request(DELETED + "/linkset").get()) {
            assertEquals(410, res.getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"*/* | 200", "application/* | 200", "application/linkset+json | 200",
        "text/html, application/linkset+json;q=0.5 | 200", "application/json | 406", JSON_LD + " | 406",
        TURTLE + " | 406", "application/linkset | 406"})
    void testLinksetSyntax(final String accept, final int status) {
        try (final Response res = request(DOCUMENT + "/linkset").header(ACCEPT, accept).get()) {
            assertEquals(status, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "DELETE"})
    void testLinksetMethodNotAllowed(final String method) {
        final Entity<String> entity = "DELETE".equals(method) ? null : Entity.entity("{}", LINKSET_JSON);
        try (final Response res = request(DOCUMENT + "/linkset").method(method, entity)) {
            assertEquals(405, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testPutLinkset() {
        final String other = "https://example.com/other";
        final String links = """
            "License": [{"href": "https://example.com/license", "title": "A \\"free\\" license", "hreflang": ["en"],
                "x": ["1", "2"]}],
            "https://example.com/rel": [{"href": "../%s", "title": "\u00c9t\u00e9",
                "y*": [{"value": "a*b c", "language": "en"}]}],
            "author": []""".formatted(uuid(BINARY));
        final String contexts = """
            {"anchor": "/%s", "type": [{"href": "https://example.com/Type"}]},
            {"anchor": "%s", "next": [{"href": ""}]}, {"anchor": "https://example.com/empty"}"""
            .formatted(DOCUMENT, other);
        try (final Response res = putLinks(DOCUMENT, addLinks(getLinks(DOCUMENT), links, contexts))) {
            assertEquals(204, res.getStatus());
        }

        // Only the links from the client are stored, and the links to this server do not depend on its URL
        final Linkset linkset = verifyReplaced(DOCUMENT).getLinkset().orElseThrow();
        assertEquals(List.of(TRELLIS_DATA_PREFIX + DOCUMENT, other),
                linkset.linkset().stream().map(Linkset.LinkContext::anchor).toList());
        final Map<String, List<Linkset.Target>> relations = linkset.linkset().get(0).relations();
        assertEquals(Set.of("license", "https://example.com/rel", "type"), relations.keySet());
        assertEquals(TRELLIS_DATA_PREFIX + BINARY, relations.get("https://example.com/rel").get(0).href());
        assertEquals(List.of(Linkset.Target.of("https://example.com/Type")), relations.get("type"));
        assertEquals(Map.of("next", List.of(Linkset.Target.of(TRELLIS_DATA_PREFIX + DOCUMENT + "/linkset"))),
                linkset.linkset().get(1).relations());
        // The description and the other graphs do not change
        assertTrue(stored.contains(Quad.create(Trellis.PreferUserManaged, id(DOCUMENT), DC.title, TITLE)));
        assertTrue(stored.contains(Quad.create(EXTENSION_GRAPH, id(DOCUMENT), DC.subject, TITLE)));
        verifyUpdateNotification(uri(DOCUMENT));

        final Resource resource = resourceService.get(id(DOCUMENT));
        when(resource.getLinkset()).thenReturn(Optional.of(linkset));
        try (final Response res = request(DOCUMENT).get()) {
            assertEquals(Set.of(LWS_DATA_RESOURCE, LDP.Resource.getURI(), "https://example.com/Type"),
                    links(res, "type"));
            final List<String> headers = res.getStringHeaders().get(LINK);
            assertTrue(headers.contains("<https://example.com/license>; rel=\"license\"; "
                        + "title=\"A \\\"free\\\" license\"; hreflang=\"en\"; x=\"1\"; x=\"2\""));
            assertTrue(headers.contains("<" + uri(BINARY) + ">; rel=\"https://example.com/rel\"; "
                        + "title*=UTF-8''%C3%89t%C3%A9; y*=UTF-8'en'a%2Ab%20c"));
            assertTrue(headers.contains("<" + uri(DOCUMENT + "/linkset") + ">; rel=\"next\"; anchor=\"" + other
                        + "\""));
        }

        // The same linkset does not change anything
        clearInvocations(resourceService);
        final String current = getLinks(DOCUMENT);
        try (final Response res = putLinks(DOCUMENT, current)) {
            assertEquals(204, res.getStatus());
        }
        assertEquals(Optional.of(linkset), verifyReplaced(DOCUMENT).getLinkset());

        // A change of the content keeps the links
        clearInvocations(resourceService);
        try (final Response res = update(DOCUMENT, "PUT")) {
            assertEquals(204, res.getStatus());
        }
        assertEquals(Optional.of(linkset), verifyReplaced(DOCUMENT).getLinkset());
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOT, CONTAINER, DOCUMENT})
    void testPutLinksetWithoutClientLinks(final String path) {
        final String links = getLinks(path);
        final String identifier = ROOT.equals(path) ? "storage" : path;
        final Resource resource = resourceService.get(id(identifier));
        when(resource.getLinkset()).thenReturn(Optional.of(new Linkset(List.of(new Linkset.LinkContext(
                                "https://example.com/other", Map.of("next", List.of(Linkset.Target.of("urn:a"))))))));
        assertNotEquals(links, getLinks(path));
        try (final Response res = putLinks(path, links)) {
            assertEquals(204, res.getStatus());
        }
        assertEquals(Optional.empty(), verifyReplaced(identifier).getLinkset());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        // A changed or a missing link
        "/description\" | /other\" | InvalidProperty",
        "\"describedby\" | \"other\" | InvalidProperty",
        "\"linkset\":[{\"href\" | \"other\":[{\"href\" | InvalidProperty",
        "ns/lws#storage\" | ns/lws#other\" | InvalidProperty",
        "\"up\" | \"other\" | InvalidProperty",
        "\"type\":[ | \"other\":[ | InvalidType",
        "lws#DataResource | lws#Container | InvalidType",
        // An added link
        "\"up\":[ | \"up\":[{\"href\":\"https://example.com/\"}, | InvalidProperty",
        "\"up\":[ | \"UP\":[{\"href\":\"https://example.com/\"}],\"up\":[ | InvalidProperty",
        "\"up\":[ | \"timemap\":[{\"href\":\"https://example.com/\"}],\"up\":[ | InvalidProperty",
        "\"type\":[ | \"type\":[{\"href\":\"https://www.w3.org/ns/lws#Container\"}, | InvalidType",
        "\"type\":[ | \"type\":[{\"href\":\"http://www.w3.org/ns/ldp#RDFSource\"}, | InvalidType",
        // Another context
        "\"linkset\":[{\"anchor\" | "
            + "\"linkset\":[{\"anchor\":\"urn:a\",\"up\":[{\"href\":\"\"}]},{\"anchor\" | InvalidProperty"})
    void testPutLinksetServerManaged(final String current, final String changed, final String constraint) {
        final String links = getLinks(DOCUMENT);
        assertTrue(links.contains(current));
        try (final Response res = putLinks(DOCUMENT, links.replace(current, changed))) {
            assertEquals(409, res.getStatus());
            assertEquals(Set.of(Trellis.getNamespace() + constraint), links(res, LDP.constrainedBy.getURI()));
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({ROOT + ",up,409", CONTAINER + ",next,409", CONTAINER + ",first,409", DOCUMENT + ",next,204"})
    void testPutLinksetReservedRelations(final String path, final String relation, final int status) {
        final String links = addLinks(getLinks(path), "\"" + relation + "\":[{\"href\":\"https://example.com/\"}]", "");
        try (final Response res = putLinks(path, links)) {
            assertEquals(status, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "\"a b\":[{\"href\":\"urn:a\"}]",
        "\"/a\":[{\"href\":\"urn:a\"}]",
        "\"\":[{\"href\":\"urn:a\"}]",
        "\"a\":[{}]",
        "\"a\":[\"urn:a\"]",
        "\"a\":[{\"href\":\"urn:a>; rel=up\"}]",
        "\"a\":[{\"href\":\"http://[\"}]",
        "\"a\":[{\"href\":\"urn:a\\r\\nX: 1\"}]",
        "\"a\":[{\"href\":\"urn:a\",\"title\":\"a\\r\\nX: 1\"}]",
        "\"a\":[{\"href\":\"urn:a\",\"title\":\"a\\u0000\"}]",
        "\"a\":[{\"href\":\"urn:a\",\"title\":\"a\\ud800\"}]",
        "\"a\":[{\"href\":\"urn:a\",\"type\":\"a\\n\"}]",
        "\"a\":[{\"href\":\"urn:a\",\"hreflang\":[\"a\\n\"]}]",
        "\"a\":[{\"href\":\"urn:a\",\"title*\":[{\"value\":\"a\",\"language\":\"a'b\"}]}]",
        "\"a\":[{\"href\":\"urn:a\",\"Rel\":[\"up\"]}]",
        "\"a\":[{\"href\":\"urn:a\",\"anchor\":[\"urn:b\"]}]",
        "\"a\":[{\"href\":\"urn:a\",\"b c\":[\"d\"]}]",
        "\"a\":[{\"href\":\"urn:a\",\"b\":[\"a\\n\"]}]",
        "\"a\":[{\"href\":\"urn:a\",\"b*\":[\"c\"]}]",
        "\"a\":[{\"href\":\"urn:a\",\"b\":[{\"value\":\"c\"}]}]"})
    void testPutLinksetInvalid(final String link) {
        try (final Response res = putLinks(DOCUMENT, addLinks(getLinks(DOCUMENT), link, ""))) {
            assertEquals(400, res.getStatus());
            assertFalse(res.readEntity(String.class).contains("jackson"));
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "{\"linkset\":[{\"up\":[{\"href\":\"urn:a\"}]}]} | application/linkset+json | 400",
        "{} | application/linkset+json | 400", "[ | application/linkset+json | 400",
        "{} | application/json | 415", "{} | application/linkset | 415", "{} | text/turtle | 415",
        "{} | */* | 415"})
    void testPutLinksetInvalidDocument(final String body, final String type, final int status) {
        try (final Response res = request(DOCUMENT + "/linkset").put(Entity.entity(body, type))) {
            assertEquals(status, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testPutLinksetTooLarge() {
        final String link = "\"a\":[{\"href\":\"urn:a\",\"title\":\"%s\"}]";
        final int length = "<urn:a>; rel=\"a\"; title=\"\"".length();
        final int max = UpdateHandler.DEFAULT_LINKSET_MAX_LENGTH;
        try (final Response res = putLinks(DOCUMENT, addLinks(getLinks(DOCUMENT),
                        link.formatted("a".repeat(max - length + 1)), ""))) {
            assertEquals(413, res.getStatus());
        }
        verifyNothingWritten();
        try (final Response res = putLinks(DOCUMENT, addLinks(getLinks(DOCUMENT),
                        link.formatted("a".repeat(max - length)), ""))) {
            assertEquals(204, res.getStatus());
        }
    }

    @Test
    void testPutLinksetConditions() {
        final String path = DOCUMENT + "/linkset";
        final String links = getLinks(DOCUMENT);
        final String resourceTag;
        try (final Response res = request(DOCUMENT).head()) {
            resourceTag = res.getHeaderString("ETag");
        }
        try (final Response res = request(path).header(IF_MATCH, resourceTag).put(Entity.entity(links, LINKSET_JSON))) {
            assertEquals(412, res.getStatus());
        }
        verifyNothingWritten();
        final String etag;
        try (final Response res = request(path).head()) {
            etag = res.getHeaderString("ETag");
        }
        try (final Response res = request(path).header(IF_MATCH, etag).put(Entity.entity(links, LINKSET_JSON))) {
            assertEquals(204, res.getStatus());
        }
    }

    @Test
    void testPutLinksetConcurrentChange() {
        final String links = getLinks(DOCUMENT);
        doAnswer(inv -> {
            final Resource before = resourceService.get(id(DOCUMENT));
            final Resource changed = add(DOCUMENT, LDP.NonRDFSource, before.stream(Trellis.PreferUserManaged).toList());
            when(changed.getBinaryMetadata()).thenReturn(Optional.of(DOCUMENT_METADATA));
            when(changed.getLinkset()).thenReturn(Optional.of(new Linkset(List.of())));
            return null;
        }).when(resourceService).touch(id(DOCUMENT));
        try (final Response res = putLinks(DOCUMENT, links)) {
            assertEquals(409, res.getStatus());
        }
        verify(resourceService, never()).replace(any(), any());
    }

    @ParameterizedTest
    @CsvSource({MISSING + ",404", DELETED + ",410"})
    void testPutLinksetMissing(final String path, final int status) {
        try (final Response res = putLinks(path, "{}")) {
            assertEquals(status, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testPatchLinkset() {
        final String patch = """
            [{"op": "test", "path": "/linkset/0/up/0/href", "value": "%s"},
             {"op": "add", "path": "/linkset/0/license", "value": [{"href": "https://example.com/a"}]},
             {"op": "add", "path": "/linkset/0/license/-", "value": {"href": "https://example.com/b"}},
             {"op": "replace", "path": "/linkset/0/license/0/href", "value": "https://example.com/c"},
             {"op": "copy", "from": "/linkset/0/license", "path": "/linkset/0/https:~1~1example.com~1rel"},
             {"op": "remove", "path": "/linkset/0/license/1"},
             {"op": "add", "path": "/linkset/0/type/-", "value": {"href": "https://example.com/Type"}}]"""
            .formatted(uri(ROOT));
        try (final Response res = patchLinks(DOCUMENT, patch)) {
            assertEquals(204, res.getStatus());
        }
        final Linkset linkset = verifyReplaced(DOCUMENT).getLinkset().orElseThrow();
        final Linkset.Target target = Linkset.Target.of("https://example.com/c");
        assertEquals(new Linkset(List.of(new Linkset.LinkContext(TRELLIS_DATA_PREFIX + DOCUMENT, Map.of(
                                "license", List.of(target),
                                "https://example.com/rel", List.of(target, Linkset.Target.of("https://example.com/b")),
                                "type", List.of(Linkset.Target.of("https://example.com/Type")))))), linkset);
        assertTrue(stored.contains(Quad.create(Trellis.PreferUserManaged, id(DOCUMENT), DC.title, TITLE)));
        verifyUpdateNotification(uri(DOCUMENT));

        // The patch applies to the stored links, too
        clearInvocations(resourceService);
        final Resource resource = resourceService.get(id(DOCUMENT));
        when(resource.getLinkset()).thenReturn(Optional.of(linkset));
        try (final Response res = patchLinks(DOCUMENT, """
                    [{"op": "remove", "path": "/linkset/0/license"},
                     {"op": "remove", "path": "/linkset/0/https:~1~1example.com~1rel"},
                     {"op": "remove", "path": "/linkset/0/type/2"}]""")) {
            assertEquals(204, res.getStatus());
        }
        assertEquals(Optional.empty(), verifyReplaced(DOCUMENT).getLinkset());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "\"replace\",\"path\":\"/linkset/0/up/0/href\",\"value\":\"https://example.com/\" | InvalidProperty",
        "\"remove\",\"path\":\"/linkset/0/describedby\" | InvalidProperty",
        "\"remove\",\"path\":\"/linkset/0\" | InvalidProperty",
        "\"remove\",\"path\":\"/linkset/0/type/0\" | InvalidType"})
    void testPatchLinksetServerManaged(final String operation, final String constraint) {
        try (final Response res = patchLinks(DOCUMENT, "[{\"op\":" + operation + "}]")) {
            assertEquals(409, res.getStatus());
            assertEquals(Set.of(Trellis.getNamespace() + constraint), links(res, LDP.constrainedBy.getURI()));
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        // The patch is not valid
        "[ | 400", "{} | 400", "1 | 400", "[1] | 400", "[{}] | 400",
        "[{\"path\":\"/linkset\"}] | 400",
        "[{\"op\":\"other\",\"path\":\"/linkset\"}] | 400",
        "[{\"op\":1,\"path\":\"/linkset\"}] | 400",
        "[{\"op\":\"remove\"}] | 400",
        "[{\"op\":\"remove\",\"path\":null}] | 400",
        "[{\"op\":\"remove\",\"path\":\"linkset\"}] | 400",
        "[{\"op\":\"add\",\"path\":\"/linkset/0/a\"}] | 400",
        "[{\"op\":\"move\",\"path\":\"/linkset/0/a\"}] | 400",
        "[{\"op\":\"copy\",\"from\":1,\"path\":\"/linkset/0/a\"}] | 400",
        // An error in a later operation
        "[{\"op\":\"remove\",\"path\":\"/other\"},{\"op\":\"remove\"}] | 400",
        // The patch does not apply
        "[{\"op\":\"test\",\"path\":\"/linkset/0/anchor\",\"value\":\"urn:a\"}] | 409",
        "[{\"op\":\"remove\",\"path\":\"/linkset/0/other\"}] | 409",
        "[{\"op\":\"remove\",\"path\":\"/linkset/9\"}] | 409",
        "[{\"op\":\"remove\",\"path\":\"/linkset/99999999999\"}] | 409",
        "[{\"op\":\"remove\",\"path\":\"/linkset/0/anchor/a\"}] | 409",
        "[{\"op\":\"remove\",\"path\":\"\"}] | 409",
        "[{\"op\":\"move\",\"from\":\"/linkset\",\"path\":\"/linkset/0\"}] | 409",
        // The result is not a valid linkset
        "[{\"op\":\"replace\",\"path\":\"\",\"value\":[]}] | 422",
        "[{\"op\":\"remove\",\"path\":\"/linkset\"}] | 422",
        "[{\"op\":\"remove\",\"path\":\"/linkset/0/anchor\"}] | 422",
        "[{\"op\":\"add\",\"path\":\"/linkset/0/a\",\"value\":1}] | 422",
        "[{\"op\":\"add\",\"path\":\"/linkset/0/a\",\"value\":[{\"href\":\"http://[\"}]}] | 422"})
    void testPatchLinksetInvalid(final String patch, final int status) {
        try (final Response res = patchLinks(DOCUMENT, patch)) {
            assertEquals(status, res.getStatus());
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @ValueSource(strings = {LINKSET_JSON, "application/json", "application/merge-patch+json", SPARQL_UPDATE})
    void testPatchLinksetMediaType(final String type) {
        try (final Response res = request(DOCUMENT + "/linkset").method("PATCH", Entity.entity("[]", type))) {
            assertEquals(415, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testPatchLinksetTooLarge() {
        // Each operation doubles the size of the document
        final String copy = ",{\"op\":\"copy\",\"from\":\"/a\",\"path\":\"/a/-\"}";
        final String add = "{\"op\":\"add\",\"path\":\"/a\",\"value\":[1]}";
        // Each operation doubles the depth of the document
        final StringBuilder deep = new StringBuilder("[{\"op\":\"add\",\"path\":\"/a\",\"value\":[[]]}");
        for (int depth = 1; depth < 5000; depth *= 2) {
            deep.append(",{\"op\":\"copy\",\"from\":\"/a\",\"path\":\"/a").append("/0".repeat(depth)).append("\"}");
        }
        final String test = "{\"op\":\"test\",\"path\":\"/linkset/0/anchor\",\"value\":\"" + uri(DOCUMENT) + "\"}";
        final int max = LinksetPatch.MAX_OPERATIONS;
        final Map<String, Integer> patches = Map.of("[" + add + copy.repeat(60) + "]", 413, deep + "]", 409,
                "[".repeat(5000) + "]".repeat(5000), 400,
                "[" + test + ("," + test).repeat(max) + "]", 413,
                "[{\"op\":\"add\",\"path\":\"/linkset/0/a\",\"value\":[{\"href\":\"urn:a\",\"title\":\""
                    + "a".repeat(UpdateHandler.DEFAULT_LINKSET_MAX_LENGTH) + "\"}]}]", 413);
        patches.forEach((patch, status) -> {
            try (final Response res = patchLinks(DOCUMENT, patch)) {
                assertEquals(status, res.getStatus());
            }
        });
        verifyNothingWritten();
        try (final Response res = patchLinks(DOCUMENT, "[" + test + ("," + test).repeat(max - 1) + "]")) {
            assertEquals(204, res.getStatus());
        }
    }

    @Test
    void testPatchLinksetConditions() {
        final String path = DOCUMENT + "/linkset";
        final Entity<String> patch = Entity.entity("[]", JSON_PATCH);
        final String etag;
        try (final Response res = request(path).head()) {
            assertEquals(JSON_PATCH, res.getHeaderString(ACCEPT_PATCH));
            etag = res.getHeaderString("ETag");
        }
        try (final Response res = request(path).header(IF_MATCH, "\"other\"").method("PATCH", patch)) {
            assertEquals(412, res.getStatus());
        }
        verifyNothingWritten();
        try (final Response res = request(path).header(IF_MATCH, etag).method("PATCH", patch)) {
            assertEquals(204, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {JSON_LD, N_TRIPLES, "text/html"})
    void testDocumentIsNotNegotiated(final String accept) {
        try (final Response res = request(DOCUMENT).header(ACCEPT, accept).get()) {
            assertEquals(406, res.getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
        "*/* | " + TURTLE,
        TURTLE + " | " + TURTLE,
        N_TRIPLES + " | " + N_TRIPLES,
        "application/* | " + N_TRIPLES,
        JSON_LD + ", " + TURTLE + ";q=0.5 | " + TURTLE})
    void testDescriptionSyntax(final String accept, final String type) {
        for (final String path : List.of(DOCUMENT, CONTAINER)) {
            try (final Response res = request(path + "/description").header(ACCEPT, accept).get()) {
                assertEquals(200, res.getStatus());
                assertEquals(type, res.getMediaType().toString());
                assertTrue(triples(res, path).contains(Triple.create(url(path), DC.title, TITLE)));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {JSON_LD, LISTING_TYPE, "application/json", "text/html"})
    void testDescriptionNotAcceptable(final String accept) {
        for (final String path : List.of(DOCUMENT, CONTAINER)) {
            try (final Response res = request(path + "/description").header(ACCEPT, accept).get()) {
                assertEquals(406, res.getStatus());
            }
        }
    }

    @Test
    void testReplaceDescriptionWithNTriples() {
        final String triple = "<" + uri(DOCUMENT) + "> <" + DC.subject.getURI() + "> \"A subject\" .";
        try (final Response res = request(DOCUMENT + "/description").put(Entity.entity(triple, N_TRIPLES))) {
            assertEquals(204, res.getStatus());
        }
        assertTrue(stored.contains(Quad.create(Trellis.PreferUserManaged, id(DOCUMENT), DC.subject,
                        createLiteralString("A subject"))));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
        JSON_LD + " | " + LISTING_TYPE,
        LISTING_TYPE + " | " + LISTING_TYPE,
        JSON_LD + "; profile=\"http://www.w3.org/ns/json-ld#compacted\" | " + LISTING_TYPE,
        JSON_LD + "; profile=\"http://www.w3.org/ns/json-ld#expanded\" | " + LISTING_TYPE,
        JSON_LD + "; profile=\"https://example.com/unknown\" | " + LISTING_TYPE,
        TURTLE + ";q=0.5, " + JSON_LD + " | " + LISTING_TYPE,
        "application/* | " + LISTING_TYPE,
        "*/* | " + LISTING_TYPE,
        "text/html, */*;q=0.8 | " + LISTING_TYPE,
        "application/json | application/json",
        JSON_LD + ";q=0.5, application/json | application/json"})
    void testListing(final String accept, final String type) {
        setDetailedMembers(MODIFIED, 12L);
        final String prefer = "return=representation; omit=\"" + LDP.PreferContainment.getURI() + "\"";
        // The members are a required part of this form, so clients cannot leave them out
        try (final Response res = request(ROOT).header(ACCEPT, accept).header(PREFER, prefer).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(MediaType.valueOf(type), res.getMediaType());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertNull(res.getHeaderString(PREFERENCE_APPLIED));
            assertContainerTypes(res);
            assertEquals(listing(ROOT, 2)
                    .add("items", Json.createArrayBuilder()
                        .add(item(DOCUMENT, Json.createObjectBuilder().add("format", TURTLE)))
                        .add(item(BINARY, Json.createObjectBuilder().add("format", "text/plain").add("size", 12))))
                    .build(), json(res));
            assertTrue(links(res, "next").isEmpty());
        }
    }

    @Test
    void testListingWithContainerAndIncompleteBinary() {
        final BinaryMetadata metadata = BinaryMetadata.builder(BINARY_ID).build();
        members.put(id(CONTAINER), List.of(
                    new ContainerMember(id(BINARY), LDP.NonRDFSource, MODIFIED, Optional.of(metadata)),
                    new ContainerMember(id(EMPTY), LDP.BasicContainer, MODIFIED, Optional.empty())));
        try (final Response res = listingRequest(CONTAINER).get()) {
            assertEquals(listing(CONTAINER, 2)
                    .add("items", Json.createArrayBuilder()
                        .add(item(BINARY, Json.createObjectBuilder().add("format", "application/octet-stream")))
                        .add(Json.createObjectBuilder().add("id", uri(EMPTY)).add("type", "Container")
                            .add("modified", "2017-05-31T20:32:09Z")))
                    .build(), json(res));
        }
    }

    @Test
    void testEmptyListing() {
        try (final Response res = listingRequest(EMPTY).get()) {
            assertEquals(listing(EMPTY, 0).add("items", Json.createArrayBuilder()).build(), json(res));
            // A client can use this entity tag to delete the container
            assertEquals(RequestContext.getEntityTag(resourceService.get(id(EMPTY))), res.getEntityTag());
        }
    }

    @Test
    void testListingPages() {
        setMembers(CONTAINER, DOCUMENT, BINARY, MISSING);
        final EntityTag etag;
        try (final Response res = listingRequest(CONTAINER).get()) {
            assertEquals(Set.of(uri(CONTAINER)), links(res, "first"));
            assertEquals(Set.of(uri(CONTAINER + "/pages/" + uuid(BINARY))), links(res, "next"));
            etag = res.getEntityTag();
            final JsonObject json = json(res);
            assertEquals(3, json.getInt("totalItems"));
            assertEquals(List.of(uri(DOCUMENT), uri(BINARY)), itemIds(json));
        }
        try (final Response res = listingRequest(CONTAINER + "/pages/" + uuid(BINARY)).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(MediaType.valueOf(LISTING_TYPE), res.getMediaType());
            assertEquals(Set.of(uri(CONTAINER)), links(res, "first"));
            assertTrue(links(res, "next").isEmpty());
            assertNotEquals(etag, res.getEntityTag());
            final JsonObject json = json(res);
            assertEquals(uri(CONTAINER), json.getString("id"));
            assertEquals(3, json.getInt("totalItems"));
            assertEquals(List.of(uri(MISSING)), itemIds(json));
        }
    }

    @ParameterizedTest
    @CsvSource({"1, 12", "0, 13"})
    void testListingChangesWithMembers(final int seconds, final long size) {
        setDetailedMembers(MODIFIED, 12L);
        final String etag;
        try (final Response res = listingRequest(ROOT).get()) {
            etag = res.getHeaderString("ETag");
            assertEquals(Date.from(MODIFIED), res.getLastModified());
        }
        try (final Response res = listingRequest(ROOT).header(IF_NONE_MATCH, etag).get()) {
            assertEquals(304, res.getStatus());
        }
        final Instant modified = MODIFIED.plusSeconds(seconds);
        setDetailedMembers(modified, size);
        try (final Response res = listingRequest(ROOT).header(IF_NONE_MATCH, etag).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Date.from(modified), res.getLastModified());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
        "text/* | " + TURTLE,
        TURTLE + " | " + TURTLE,
        TURTLE + LWS_PROFILE + " | " + TURTLE,
        TURTLE + "; profile=\"https://example.com/unknown\" | " + TURTLE,
        "application/json;q=0.5, " + TURTLE + " | " + TURTLE,
        N_TRIPLES + " | " + N_TRIPLES,
        N_TRIPLES + LWS_PROFILE + " | " + N_TRIPLES})
    void testListingIsIsomorphic(final String accept, final String type) {
        final BinaryMetadata sized = BinaryMetadata.builder(BINARY_ID).mimeType("text/plain").size(12L).build();
        final BinaryMetadata incomplete = BinaryMetadata.builder(BINARY_ID).build();
        members.put(id(CONTAINER), List.of(
                    new ContainerMember(id(DOCUMENT), LDP.NonRDFSource, MODIFIED, Optional.of(DOCUMENT_METADATA)),
                    new ContainerMember(id(BINARY), LDP.NonRDFSource, MODIFIED, Optional.of(sized)),
                    new ContainerMember(id(MISSING), LDP.NonRDFSource, MODIFIED, Optional.of(incomplete)),
                    new ContainerMember(id(EMPTY), LDP.BasicContainer, MODIFIED, Optional.empty())));
        addProperties();
        for (final String path : List.of(CONTAINER, CONTAINER + "/pages/" + uuid(BINARY), EMPTY)) {
            final EntityTag etag;
            final Graph expected;
            try (final Response res = listingRequest(path).get()) {
                etag = res.getEntityTag();
                expected = readJsonLd(json(res));
            }
            assertFalse(expected.isEmpty());
            try (final Response res = request(path).header(ACCEPT, accept).get();
                    final Response other = request(path).header(ACCEPT, accept).get()) {
                assertEquals(200, res.getStatus());
                assertEquals(MediaType.valueOf(type + LWS_PROFILE), res.getMediaType());
                assertEquals(etag, res.getEntityTag());
                final String content = res.readEntity(String.class);
                final Graph graph = readTurtle(content, path);
                assertTrue(expected.isIsomorphicWith(graph), () -> "Expected " + expected + " but got " + graph);
                assertEquals(content, other.readEntity(String.class), "Check that the content is stable");
            }
        }
    }

    @Test
    void testListingProperties() {
        members.put(id(CONTAINER), List.of(
                    new ContainerMember(id(DOCUMENT), LDP.NonRDFSource, MODIFIED, Optional.of(DOCUMENT_METADATA)),
                    new ContainerMember(id(EMPTY), LDP.BasicContainer, MODIFIED, Optional.empty())));
        addProperties();
        final EntityTag etag;
        final JsonObject expected = listing(CONTAINER, 2)
            .add("items", Json.createArrayBuilder()
                .add(item(DOCUMENT, Json.createObjectBuilder().add("format", TURTLE))
                    .add(DC.relation.getURI(), Json.createObjectBuilder().add("@id", uri(BINARY)))
                    .add(DC.title.getURI(), Json.createArrayBuilder()
                        .add("A title")
                        .add(Json.createObjectBuilder().add("@value", "Un titre").add("@language", "fr"))
                        .add(Json.createObjectBuilder().add("@value", "007")
                            .add("@type", "http://www.w3.org/2001/XMLSchema#integer"))))
                .add(Json.createObjectBuilder().add("id", uri(EMPTY)).add("type", "Container")
                    .add("modified", "2017-05-31T20:32:09Z").add(DC.title.getURI(), "A title")))
            .build();
        try (final Response res = listingRequest(CONTAINER).get()) {
            assertEquals(expected, json(res));
            etag = res.getEntityTag();
        }

        // The storage layer can return the properties in any order
        Collections.reverse(properties);
        try (final Response res = listingRequest(CONTAINER).get()) {
            assertEquals(etag, res.getEntityTag());
        }
        properties.removeIf(triple -> triple.getObject().equals(TITLE));
        try (final Response res = listingRequest(CONTAINER).get()) {
            assertNotEquals(etag, res.getEntityTag());
        }
    }

    @Test
    void testLongPropertiesAreLeftOut() {
        final String longest = "a".repeat(MAX_LENGTH);
        final String iri = "http://example.com/";
        final String longestIri = iri + "a".repeat(MAX_LENGTH - iri.length());
        properties.addAll(List.of(
                    Triple.create(id(BINARY), DC.title, createLiteralString(longest)),
                    Triple.create(id(BINARY), DC.title, createLiteralString(longest + "a")),
                    Triple.create(id(BINARY), DC.relation, createURI(longestIri)),
                    Triple.create(id(BINARY), DC.relation, createURI(longestIri + "a"))));
        try (final Response res = listingRequest(CONTAINER).get()) {
            final JsonObject member = json(res).getJsonArray("items").getJsonObject(0);
            assertEquals(Json.createValue(longest), member.get(DC.title.getURI()));
            assertEquals(Json.createObjectBuilder().add("@id", longestIri).build(), member.get(DC.relation.getURI()));
        }
    }

    @Test
    void testExposedPropertiesSetting() {
        final String key = ExposedProperties.CONFIG_LWS_EXPOSED_PROPERTIES;
        assertEquals(List.of(DC.title.getURI()), new ExposedProperties().getNames());
        try {
            System.setProperty(key, " http://example.com/a, urn:b,http://example.com/a");
            assertEquals(List.of("http://example.com/a", "urn:b"), new ExposedProperties().getNames());
            System.setProperty(key, "");
            assertEquals(List.of(), new ExposedProperties().getNames());
            System.setProperty(key, "title");
            assertThrows(IllegalArgumentException.class, ExposedProperties::new);
            System.setProperty(key, "http://example.com/a b");
            assertThrows(IllegalArgumentException.class, ExposedProperties::new);
        } finally {
            System.clearProperty(key);
        }
    }

    @ParameterizedTest
    @CsvSource({"3, 1", "4, 2"})
    void testMaxLengthSetting(final String maxLength, final int count) {
        final String key = ExposedProperties.CONFIG_LWS_EXPOSED_PROPERTIES_MAX_LENGTH;
        properties.addAll(List.of(
                    Triple.create(id(BINARY), DC.title, createLiteralString("abc")),
                    Triple.create(id(BINARY), DC.title, createLiteralString("abcd"))));
        try {
            System.setProperty(key, maxLength);
            final ExposedProperties configured = new ExposedProperties();
            configured.resourceService = resourceService;
            assertEquals(count, configured.read(members.get(id(CONTAINER)), uri("")).get(id(BINARY)).size());
            System.setProperty(key, "0");
            assertThrows(IllegalArgumentException.class, ExposedProperties::new);
        } finally {
            System.clearProperty(key);
        }
    }

    @Test
    void testNoExposedProperties() {
        final ResourceService service = mock(ResourceService.class);
        final ExposedProperties none = new ExposedProperties(List.of(), MAX_LENGTH);
        none.resourceService = service;
        assertEquals(Map.of(), none.read(members.get(id(CONTAINER)), uri("")));
        verifyNoInteractions(service);
        final String description = new String(org.trellisldp.lws.Json.write(
                    StorageDescription.from(uri(""), uri(ROOT), none.getNames())), UTF_8);
        assertFalse(description.contains("capability"));
    }

    @Test
    void testListingTerms() {
        final BinaryMetadata metadata = BinaryMetadata.builder(BINARY_ID).mimeType("text/plain").size(12L).build();
        members.put(id(CONTAINER), List.of(
                    new ContainerMember(id(BINARY), LDP.NonRDFSource, MODIFIED, Optional.of(metadata)),
                    new ContainerMember(id(EMPTY), LDP.BasicContainer, MODIFIED, Optional.empty())));
        try (final Response res = request(CONTAINER).header(ACCEPT, TURTLE).get()) {
            final Graph graph = readTurtle(res.readEntity(String.class), CONTAINER);
            final Node modified = createLiteralDT("2017-05-31T20:32:09Z", XSDDatatype.XSDdateTime);
            assertTrue(graph.contains(url(BINARY), DC.modified, modified));
            assertTrue(graph.contains(url(EMPTY), DC.modified, modified));
            assertTrue(graph.contains(Node.ANY, createURI("http://www.w3.org/ns/dcat#mediaType"),
                        createURI("https://www.iana.org/assignments/media-types/text/plain")));
            assertTrue(graph.contains(Node.ANY, createURI("http://www.w3.org/ns/dcat#byteSize"),
                        createLiteralDT("12", XSDDatatype.XSDnonNegativeInteger)));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "text/plain; charset=utf-8 | text/plain",
        "text/plain ;charset=utf-8 | text/plain",
        "application/ld+json | application/ld+json",
        "text/a^b | application/octet-stream",
        "text/a> <b | application/octet-stream",
        "unknown | application/octet-stream"})
    void testListingMediaType(final String mimeType, final String format) {
        final BinaryMetadata metadata = BinaryMetadata.builder(BINARY_ID).mimeType(mimeType).build();
        members.put(id(CONTAINER), List.of(
                    new ContainerMember(id(BINARY), LDP.NonRDFSource, MODIFIED, Optional.of(metadata))));
        final JsonObject json;
        try (final Response res = listingRequest(CONTAINER).get()) {
            json = json(res);
        }
        assertEquals(listing(CONTAINER, 1).add("items", Json.createArrayBuilder()
                    .add(item(BINARY, Json.createObjectBuilder().add("format", format)))).build(), json);
        try (final Response res = request(CONTAINER).header(ACCEPT, N_TRIPLES).get()) {
            assertTrue(readJsonLd(json).isIsomorphicWith(readTurtle(res.readEntity(String.class), CONTAINER)));
        }
    }

    @Test
    void testListingNotAcceptable() {
        try (final Response res = request(CONTAINER).header(ACCEPT, "text/html").get()) {
            assertEquals(406, res.getStatus());
        }
        try (final Response res = request(CONTAINER).header(ACCEPT, "application/trig" + LWS_PROFILE).get()) {
            assertEquals(406, res.getStatus());
        }
    }

    @Test
    void testVersionIsNotAListing() {
        turnOnVersions();
        addVersions(CONTAINER, LDP.BasicContainer);
        try (final Response res = listingRequest(CONTAINER).get()) {
            assertVersionLinks(res, CONTAINER);
        }
        try (final Response res = request(CONTAINER + LAST_PATH).header(ACCEPT, JSON_LD).get()) {
            assertEquals(200, res.getStatus());
            assertFalse(res.readEntity(String.class).contains("totalItems"));
        }
        try (final Response res = request(CONTAINER + LAST_PATH).get()) {
            assertTrue(triples(res, CONTAINER).contains(Triple.create(url(CONTAINER), DC.title, TITLE)));
        }
    }

    @Test
    void testPreferOmitUserManaged() {
        turnOnVersions();
        addVersions(CONTAINER, LDP.BasicContainer);
        final String omit = "; omit=\"" + Trellis.PreferUserManaged.getURI() + "\"";
        final String path = CONTAINER + LAST_PATH;
        try (final Response res = request(path).header(PREFER, "return=representation" + omit).get()) {
            assertEquals("return=representation", res.getHeaderString(PREFERENCE_APPLIED));
            assertEquals("Accept,Origin,Prefer", res.getHeaderString(VARY));
            assertTrue(triples(res, CONTAINER).stream().noneMatch(t -> t.getPredicate().equals(DC.title)));
        }
        try (final Response res = request(path).header(PREFER, "return=minimal" + omit).get()) {
            assertEquals(200, res.getStatus());
            assertNull(res.getHeaderString(PREFERENCE_APPLIED));
            assertTrue(triples(res, CONTAINER).stream().anyMatch(t -> t.getPredicate().equals(DC.title)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {CONTAINER, CONTAINER + PAGE})
    void testPreferDoesNotChangeListing(final String path) {
        setMembers(CONTAINER, DOCUMENT, BINARY, MISSING, DELETED, FAILING);
        final String prefer = "return=representation; omit=\"" + LDP.PreferContainment.getURI() + "\"";
        try (final Response res = request(path).header(PREFER, prefer).get();
                final Response other = request(path).get()) {
            assertEquals(200, res.getStatus());
            assertNull(res.getHeaderString(PREFERENCE_APPLIED));
            assertEquals(other.getEntityTag(), res.getEntityTag());
            assertEquals(links(other, "next"), links(res, "next"));
            assertEquals(2, membersOf(triples(res, CONTAINER), CONTAINER).size());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"storage", CONTAINER})
    void testPages(final String identifier) {
        final String path = "storage".equals(identifier) ? ROOT : identifier;
        final String prefix = path.endsWith("/") ? path + "pages/" : path + "/pages/";
        setMembers(identifier, DOCUMENT, BINARY, MISSING, DELETED, FAILING);
        final String second = prefix + uuid(BINARY);
        final String third = prefix + uuid(DELETED);
        final Set<EntityTag> tags = new HashSet<>();
        final Set<Triple> others;
        try (final Response res = request(path).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(uri(path)), links(res, "first"));
            assertEquals(Set.of(uri(second)), links(res, "next"));
            tags.add(res.getEntityTag());
            final Set<Triple> triples = triples(res, path);
            assertEquals(Set.of(url(DOCUMENT), url(BINARY)), membersOf(triples, path));
            others = aboutContainer(triples, path);
            assertEquals(2, others.size());
        }
        try (final Response res = request(second).get(); final Response head = request(second).head()) {
            assertEquals(200, res.getStatus());
            assertContainerTypes(res);
            assertEquals(Set.of(uri("")), links(res, STORAGE_LINK));
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals(Set.of(uri(path)), links(res, "first"));
            assertEquals(Set.of(uri(third)), links(res, "next"));
            assertEquals(Set.of(uri(third)), links(head, "next"));
            tags.add(res.getEntityTag());
            final Set<Triple> triples = triples(res, path);
            assertEquals(Set.of(url(MISSING), url(DELETED)), membersOf(triples, path));
            assertEquals(others, aboutContainer(triples, path));
        }
        try (final Response res = request(third).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(uri(path)), links(res, "first"));
            assertTrue(links(res, "next").isEmpty());
            tags.add(res.getEntityTag());
            assertEquals(Set.of(url(FAILING)), membersOf(triples(res, path), path));
        }
        assertEquals(3, tags.size(), "Check that each page has its own entity tag");
    }

    @Test
    void testSmallContainerHasNoPages() {
        // The root container has as many members as fit on one page
        try (final Response res = request(ROOT).get()) {
            assertEquals(Set.of(url(CONTAINER), url(DOCUMENT)), membersOf(triples(res, ROOT), ROOT));
            assertTrue(links(res, "first").isEmpty());
            assertTrue(links(res, "next").isEmpty());
        }
    }

    @Test
    void testPagesAndVersions() {
        turnOnVersions();
        addVersions(CONTAINER, LDP.BasicContainer);
        try (final Response res = request(CONTAINER).get()) {
            assertVersionLinks(res, CONTAINER);
        }
        setMembers(CONTAINER, DOCUMENT, BINARY, MISSING);
        try (final Response res = request(CONTAINER).get()) {
            // Memento uses the same link relation for the first version
            assertEquals(Set.of(uri(CONTAINER)), links(res, "first"));
            assertTrue(links(res, "last").isEmpty());
            assertEquals(Set.of(uri(CONTAINER)), links(res, "timegate"));
            assertEquals(Set.of(uri(CONTAINER + "/timemap")), links(res, "timemap"));
        }
        try (final Response res = request(CONTAINER + PAGE).get()) {
            assertEquals(Set.of(uri(CONTAINER)), links(res, "first"));
            assertTrue(links(res, "timemap").isEmpty());
        }
        // A version contains all of the members that were stored with it
        try (final Response res = request(CONTAINER + LAST_PATH).get()) {
            assertEquals(Set.of(url(BINARY)), membersOf(triples(res, CONTAINER), CONTAINER));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "POST", "DELETE"})
    void testPagesAreReadOnly(final String method) {
        final Entity<String> entity = "DELETE".equals(method) ? null : Entity.entity(NEW_TITLE, TURTLE);
        try (final Response res = request(CONTAINER + PAGE).method(method, entity)) {
            assertEquals(405, res.getStatus());
            assertEquals("GET,HEAD,OPTIONS", String.join(",", new TreeSet<>(res.getAllowedMethods())));
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, Integer.MAX_VALUE})
    void testInvalidPageSize(final int size) {
        assertThrows(IllegalArgumentException.class, () -> new ContainerPages(size));
    }

    @Test
    void testPageSizeSetting() {
        System.setProperty(ContainerPages.CONFIG_LWS_PAGE_SIZE, "0");
        try {
            assertThrows(IllegalArgumentException.class, ContainerPages::new);
        } finally {
            System.clearProperty(ContainerPages.CONFIG_LWS_PAGE_SIZE);
        }
        assertDoesNotThrow(() -> new ContainerPages());
    }

    @Test
    void testExtensionGraph() {
        try (final Response res = request(DOCUMENT + "/ext").get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(LDP.Resource.getURI()), links(res, "type"));
            assertEquals(Set.of(Triple.create(url(DOCUMENT), DC.subject, TITLE)), triples(res, DOCUMENT));
        }
        try (final Response res = request(CONTAINER + "/ext").get()) {
            assertEquals(404, res.getStatus());
        }
    }

    @Test
    void testBinary() {
        try (final Response res = request(BINARY).get()) {
            assertEquals(200, res.getStatus());
            assertEquals("text/plain", res.getMediaType().toString());
            assertEquals("bytes", res.getHeaderString(ACCEPT_RANGES));
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals(Set.of(uri(BINARY + "/description")), links(res, "describedby"));
            assertEquals(Set.of(LWS_DATA_RESOURCE, LDP.Resource.getURI()), links(res, "type"));
            assertEquals(CONTENT, res.readEntity(String.class));
        }
        try (final Response res = request(BINARY + "/description").get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(Triple.create(url(BINARY), DC.title, TITLE)), triples(res, BINARY));
        }
    }

    @Test
    void testBinaryIsNotNegotiatedAsRdf() {
        try (final Response res = request(BINARY).header(ACCEPT, TURTLE).get()) {
            assertEquals(406, res.getStatus());
        }
    }

    @Test
    void testBinaryRange() {
        try (final Response res = request(BINARY).header(RANGE, "bytes=5-10").get()) {
            assertEquals(206, res.getStatus());
            assertEquals("bytes 5-10/16", res.getHeaderString("Content-Range"));
            assertEquals("binary", res.readEntity(String.class));
        }
        try (final Response res = request(BINARY).header(RANGE, "bytes=100-").get()) {
            assertEquals(416, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOT, CONTAINER, CONTAINER + PAGE, DOCUMENT, DOCUMENT + "/ext", BINARY,
        BINARY + "/description"})
    void testHead(final String path) {
        try (final Response get = request(path).get(); final Response head = request(path).head()) {
            assertEquals(200, head.getStatus());
            assertFalse(head.hasEntity());
            assertEquals(get.getMediaType(), head.getMediaType());
            assertEquals(get.getEntityTag(), head.getEntityTag());
            assertEquals(get.getLinks(), head.getLinks());
            assertEquals(get.getHeaderString(VARY), head.getHeaderString(VARY));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {ROOT, CONTAINER, CONTAINER + PAGE})
    void testListingHead(final String path) {
        setMembers(CONTAINER, DOCUMENT, BINARY, MISSING);
        try (final Response get = listingRequest(path).get(); final Response head = listingRequest(path).head()) {
            assertEquals(200, head.getStatus());
            assertFalse(head.hasEntity());
            assertEquals(get.getMediaType(), head.getMediaType());
            assertEquals(get.getEntityTag(), head.getEntityTag());
            assertEquals(get.getLastModified(), head.getLastModified());
            assertEquals(get.getLinks(), head.getLinks());
        }
    }

    @Test
    void testHeadIgnoresRange() {
        try (final Response res = request(BINARY).header(RANGE, "bytes=5-10").head()) {
            assertEquals(200, res.getStatus());
        }
        verify(binaryService, never()).get(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {CONTAINER, CONTAINER + PAGE, BINARY, BINARY + "/description"})
    void testConditionalRequests(final String path) {
        final String etag;
        try (final Response res = request(path).get()) {
            etag = res.getHeaderString("ETag");
        }
        try (final Response res = request(path).header(IF_NONE_MATCH, etag).get()) {
            assertEquals(304, res.getStatus());
        }
        try (final Response res = request(path).header(IF_MATCH, etag).get()) {
            assertEquals(200, res.getStatus());
        }
        try (final Response res = request(path).header(IF_MATCH, "\"other\"").get()) {
            assertEquals(412, res.getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        ROOT + " | GET,HEAD,OPTIONS,POST",
        CONTAINER + " | GET,HEAD,OPTIONS,POST,DELETE",
        DOCUMENT + " | GET,HEAD,OPTIONS,PUT,DELETE",
        BINARY + " | GET,HEAD,OPTIONS,PUT,DELETE",
        ROOT + "description | GET,HEAD,OPTIONS,PUT,PATCH",
        BINARY + "/description | GET,HEAD,OPTIONS,PUT,PATCH",
        DOCUMENT + "/description | GET,HEAD,OPTIONS,PUT,PATCH",
        CONTAINER + PAGE + " | GET,HEAD,OPTIONS",
        DOCUMENT + "/ext | GET,HEAD,OPTIONS"})
    void testAllowedMethods(final String path, final String methods) {
        try (final Response get = request(path).get(); final Response options = request(path).options()) {
            assertEquals(204, options.getStatus());
            assertEquals(methods, options.getHeaderString(ALLOW));
            assertEquals(methods, get.getHeaderString(ALLOW));
            if (methods.contains("POST")) {
                assertAcceptPost(options);
                assertAcceptPost(get);
            } else {
                assertNull(options.getHeaderString(ACCEPT_POST));
            }
            final String patch = methods.contains("PATCH") ? SPARQL_UPDATE : null;
            assertEquals(patch, options.getHeaderString(ACCEPT_PATCH));
            assertEquals(patch, get.getHeaderString(ACCEPT_PATCH));
        }
    }

    @Test
    void testOptionsNotFound() {
        try (final Response res = request(MISSING).options()) {
            assertEquals(404, res.getStatus());
        }
        try (final Response res = request(DELETED).options()) {
            assertEquals(410, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"storage", "other", MISSING, MISSING + "/description", CONTAINER + "/", ROOT + "acl",
        ROOT + "timemap", MISSING + "/linkset", CONTAINER + PAGE + "/linkset",
        ROOT + "versions/1496262729", CONTAINER + "/acl",
        CONTAINER + "/pages", CONTAINER + "/pages/", CONTAINER + "/pages/2", CONTAINER + PAGE + "/3",
        CONTAINER + "/pages/0B0A5DC8-1F0C-4B4E-8F56-0A4E5A5B6C02", DOCUMENT + PAGE, BINARY + PAGE, MISSING + PAGE,
        CONTAINER + "/unknown"})
    void testNotFound(final String path) {
        try (final Response res = request(path).get()) {
            assertEquals(404, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/%73torage/", "/storage/%30b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c01"})
    void testOtherSpellings(final String path) throws IOException {
        // An HTTP client could normalize these paths, so send them directly
        assertTrue(getStatusLine(path).contains(" 404 "));
        assertTrue(getStatusLine("/storage/").contains(" 200 "));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "*/* | application/cid",
        "application/cid | application/cid",
        "text/html,*/*;q=0.8 | application/cid",
        "application/ld+json | application/ld+json",
        "application/cid;q=0.5,application/ld+json | application/ld+json"})
    void testStorageDescription(final String accept, final String type) {
        try (final Response res = request("").accept(accept.split(",")).get();
                final JsonReader reader = Json.createReader(res.readEntity(InputStream.class))) {
            assertEquals(200, res.getStatus());
            assertEquals(MediaType.valueOf(type), res.getMediaType());
            assertEquals("GET,HEAD", res.getHeaderString(ALLOW));
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals(Json.createObjectBuilder()
                    .add("@context", Json.createArrayBuilder().add("https://www.w3.org/ns/cid/v1")
                        .add("https://www.w3.org/ns/lws/v1"))
                    .add("id", uri(""))
                    .add("type", "Storage")
                    .add("service", Json.createArrayBuilder().add(Json.createObjectBuilder()
                            .add("type", "StorageRoot")
                            .add("serviceEndpoint", uri(ROOT))
                            .add("conformsTo", Json.createArrayBuilder().add("https://www.w3.org/TR/lws10-core/"))))
                    .add("capability", Json.createArrayBuilder().add(Json.createObjectBuilder()
                            .add("type", "ExposedMetadata")
                            .add("properties", Json.createArrayBuilder().add(DC.title.getURI())
                                .add(DC.relation.getURI()))))
                    .build(), reader.readObject());
        }
    }

    @Test
    void testStorageDescriptionHead() {
        try (final Response res = request("").head()) {
            assertEquals(200, res.getStatus());
            assertEquals(MediaType.valueOf("application/cid"), res.getMediaType());
            assertFalse(res.hasEntity());
        }
    }

    @Test
    void testStorageDescriptionNotAcceptable() {
        try (final Response res = request("").accept(TURTLE).get()) {
            assertEquals(406, res.getStatus());
        }
    }

    @Test
    void testMissingStorage() {
        when(resourceService.get(id("storage"))).thenAnswer(inv -> MISSING_RESOURCE);
        try (final Response res = request("").get()) {
            assertEquals(404, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE", "OPTIONS"})
    void testStorageDescriptionIsReadOnly(final String method) {
        final Entity<String> entity = Set.of("DELETE", "OPTIONS").contains(method) ? null
            : Entity.entity(NEW_TITLE, TURTLE);
        try (final Response res = request("").method(method, entity)) {
            assertEquals(405, res.getStatus());
            assertEquals(Set.of("GET", "HEAD"), res.getAllowedMethods());
            verifyNothingWritten();
        }
    }

    @Test
    void testDeleted() {
        try (final Response res = request(DELETED).get()) {
            assertEquals(410, res.getStatus());
        }
    }

    @Test
    void testStorageError() {
        try (final Response res = request(FAILING).get()) {
            assertEquals(500, res.getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        TURTLE + " | <>  a  <http://example.com/Type> .",
        TURTLE + " | Not RDF",
        JSON_LD + " | {\"@context\": \"https://example.com/context\", \"title\": \"A title\"}",
        "application/n-quads | <a> <b> <c> <d> ."})
    void testCreateDocument(final String type, final String body) {
        try (final Response res = request(ROOT).post(Entity.entity(body, type))) {
            assertEquals(201, res.getStatus());
            assertEquals(Set.of(LWS_DATA_RESOURCE, LDP.Resource.getURI()), links(res, "type"));
        }
        final Metadata metadata = verifyCreated("storage");
        assertEquals(LDP.NonRDFSource, metadata.getInteractionModel());
        assertEquals(Optional.of(type), metadata.getBinary().flatMap(BinaryMetadata::getMimeType));
        assertEquals(body, storedContent);
        // The server does not read the content, so it is not in the description
        assertTrue(stored.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://www.w3.org/ns/ldp#Resource", LWS_DATA_RESOURCE, "http://example.com/Type"})
    void testCreateDataResourceWithType(final String type) {
        try (final Response res = request(ROOT).header(LINK, "<" + type + ">; rel=\"type\"")
                .post(Entity.entity(DOCUMENT_CONTENT, TURTLE))) {
            assertEquals(201, res.getStatus());
        }
        assertEquals(LDP.NonRDFSource, verifyCreated("storage").getInteractionModel());
        assertEquals(DOCUMENT_CONTENT, storedContent);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://www.w3.org/ns/ldp#BasicContainer", "http://www.w3.org/ns/ldp#Container",
        LWS_CONTAINER})
    void testCreateContainer(final String type) {
        try (final Response res = request(CONTAINER).header(LINK, type("Resource") + ", <" + type + ">; rel=\"type\"")
                .header("Slug", "name").post(null)) {
            assertEquals(201, res.getStatus());
            assertContainerTypes(res);
            // The parent is only in the metadata, and never in the URL
            final Node id = createdId(res, ROOT);
            final Metadata metadata = verifyCreated(CONTAINER);
            assertEquals(id, metadata.getIdentifier());
            assertEquals(LDP.BasicContainer, metadata.getInteractionModel());
            assertEquals(Optional.of(Trellis.AnonymousAgent), metadata.getAgent());
            assertTrue(metadata.getBinary().isEmpty());
            assertTrue(stored.isEmpty());
            verifyNotifications(uri(ROOT + getUuid(res)), AS.Create, uri(CONTAINER));
        }
        verify(binaryService, never()).setContent(any(), any());
    }

    @Test
    void testCreateContainerWithEmptyContent() {
        try (final Response res = request(ROOT).header(LINK, type("BasicContainer")).post(Entity.entity("", TURTLE))) {
            assertEquals(201, res.getStatus());
            assertEquals(LDP.BasicContainer, verifyCreated("storage").getInteractionModel());
            assertTrue(stored.isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {TURTLE, "application/ld+json", "text/plain"})
    void testCreateContainerWithContent(final String type) {
        try (final Response res = request(ROOT).header(LINK, type("BasicContainer"))
                .post(Entity.entity(DOCUMENT_CONTENT, type))) {
            assertEquals(400, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testCreateBinary() {
        try (final Response res = request(CONTAINER).post(Entity.entity(CONTENT, "text/plain"))) {
            assertEquals(201, res.getStatus());
            assertEquals(Set.of(LWS_DATA_RESOURCE, LDP.Resource.getURI()), links(res, "type"));

            final Metadata metadata = verifyCreated(CONTAINER);
            assertEquals(LDP.NonRDFSource, metadata.getInteractionModel());
            final BinaryMetadata content = metadata.getBinary().orElseThrow();
            assertEquals(createURI("file:///new"), content.getIdentifier());
            assertEquals(Optional.of("text/plain"), content.getMimeType());
            assertEquals(Optional.of((long) CONTENT.getBytes(UTF_8).length), content.getSize());
            verifyNotifications(uri(ROOT + getUuid(res)), AS.Create, uri(CONTAINER));
        }
        final InOrder order = inOrder(binaryService, resourceService);
        order.verify(binaryService).setContent(any(), any());
        order.verify(resourceService).touch(id(CONTAINER));
        order.verify(resourceService).create(any(), any());
        verify(binaryService, never()).purgeContent(any());
    }

    @Test
    void testCreateBinaryFailure() {
        doThrow(new TrellisRuntimeException("Expected")).when(resourceService).create(any(), any());
        try (final Response res = request(CONTAINER).post(Entity.entity(CONTENT, "text/plain"))) {
            assertEquals(500, res.getStatus());
        }
        verify(binaryService).purgeContent(createURI("file:///new"));
        verifyNoInteractions(notificationService);
    }

    @Test
    void testCreateBinaryAndPurgeFailure() {
        doThrow(new TrellisRuntimeException("Expected")).when(resourceService).create(any(), any());
        doThrow(new TrellisRuntimeException("Purge")).when(binaryService).purgeContent(any());
        try (final Response res = request(CONTAINER).post(Entity.entity(CONTENT, "text/plain"))) {
            assertEquals(500, res.getStatus());
        }
        verify(binaryService).purgeContent(any());
    }

    @Test
    void testCreateInContainerThatIsBeingDeleted() {
        doAnswer(inv -> {
            when(resourceService.get(id(CONTAINER))).thenAnswer(get -> DELETED_RESOURCE);
            return null;
        }).when(resourceService).touch(id(CONTAINER));
        try (final Response res = request(CONTAINER).post(Entity.entity(CONTENT, "text/plain"))) {
            assertEquals(410, res.getStatus());
        }
        verify(resourceService, never()).create(any(), any());
        verify(binaryService).purgeContent(createURI("file:///new"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://www.w3.org/ns/ldp#DirectContainer", "http://www.w3.org/ns/ldp#IndirectContainer",
        "http://www.w3.org/ns/ldp#RDFSource", "http://www.w3.org/ns/ldp#NonRDFSource",
        "http://www.w3.org/ns/ldp#Unknown", "https://www.w3.org/ns/lws#Unknown"})
    void testCreateUnsupportedType(final String type) {
        try (final Response res = request(ROOT).header(LINK, "<" + type + ">; rel=\"type\"")
                .post(Entity.entity("", TURTLE))) {
            assertEquals(400, res.getStatus());
            assertEquals(Set.of(Trellis.UnsupportedInteractionModel.getURI()),
                    links(res, LDP.constrainedBy.getURI()));
        }
        verifyNothingWritten();
    }

    @Test
    void testCreateInvalidLink() {
        try (final Response res = request(ROOT).header(LINK, "invalid").post(Entity.entity(CONTENT, TURTLE))) {
            assertEquals(400, res.getStatus());
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://www.w3.org/ns/ldp#BasicContainer", LWS_CONTAINER})
    void testCreateConflictingTypes(final String type) {
        try (final Response res = request(ROOT).header(LINK, "<" + LWS_DATA_RESOURCE + ">; rel=\"type\"")
                .header(LINK, "<" + type + ">; rel=\"type\"")
                .post(Entity.entity("", TURTLE))) {
            assertEquals(400, res.getStatus());
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({DOCUMENT + ",405", BINARY + ",405", CONTAINER + "/description,405", MISSING + ",404",
        DELETED + ",410", ROOT + "acl,404"})
    void testCreateNotAllowed(final String path, final int status) {
        try (final Response res = request(path).post(Entity.entity("", TURTLE))) {
            assertEquals(status, res.getStatus());
            assertEquals(status == 405, res.getHeaderString(ALLOW) != null);
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        DOCUMENT + "/description | " + DOCUMENT + " | " + DOCUMENT,
        CONTAINER + "/description | " + CONTAINER + " | " + CONTAINER,
        ROOT + "description | storage | " + ROOT,
        BINARY + "/description | " + BINARY + " | " + BINARY})
    void testUpdateRdf(final String path, final String identifier, final String subject) {
        final Resource before = resourceService.get(id(identifier));
        for (final String method : List.of("PUT", "PATCH")) {
            clearInvocations(resourceService, notificationService);
            stored.clear();
            try (final Response res = update(path, method)) {
                assertEquals(204, res.getStatus());
                assertFalse(res.hasEntity());
            }

            final Metadata metadata = verifyReplaced(identifier);
            assertEquals(before.getInteractionModel(), metadata.getInteractionModel());
            assertEquals(before.getContainer(), metadata.getContainer());
            assertEquals(before.getBinaryMetadata().map(BinaryMetadata::getIdentifier),
                    metadata.getBinary().map(BinaryMetadata::getIdentifier));
            // A relative reference in a description refers to the resource that it describes
            assertEquals(Set.of(Triple.create(id(subject), DC.title, createLiteralString("New title"))),
                    stored.stream().filter(q -> q.getPredicate().equals(DC.title)).map(Quad::asTriple)
                    .collect(Collectors.toSet()));
            verifyUpdateNotification(uri(subject));
        }
        verify(binaryService, never()).setContent(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void testUpdateKeepsOtherGraphs(final String method) {
        try (final Response res = update(DOCUMENT + "/description", method)) {
            assertEquals(204, res.getStatus());
        }
        // The audit log is stored separately, and the server generates its own triples
        final Node id = id(DOCUMENT);
        assertEquals(Set.of(
                    Quad.create(Trellis.PreferUserManaged, id, DC.title, createLiteralString("New title")),
                    Quad.create(Trellis.PreferAccessControl, id, ACL.mode, ACL.Read),
                    Quad.create(EXTENSION_GRAPH, id, DC.subject, TITLE)), stored);
    }

    @Test
    void testReplaceContentKeepsGraphs() {
        try (final Response res = update(DOCUMENT, "PUT")) {
            assertEquals(204, res.getStatus());
        }
        assertEquals(NEW_TITLE, storedContent);
        final Node id = id(DOCUMENT);
        assertEquals(Set.of(
                    Quad.create(Trellis.PreferUserManaged, id, DC.title, TITLE),
                    Quad.create(Trellis.PreferAccessControl, id, ACL.mode, ACL.Read),
                    Quad.create(EXTENSION_GRAPH, id, DC.subject, TITLE)), stored);
    }

    @Test
    void testPutReplacesAndPatchKeepsTriples() {
        try (final Response res = update(CONTAINER + "/description", "PUT")) {
            assertEquals(204, res.getStatus());
            assertTrue(stored.stream().noneMatch(q -> q.getPredicate().equals(DC.relation)));
        }
        try (final Response res = update(CONTAINER + "/description", "PATCH")) {
            assertEquals(204, res.getStatus());
            assertTrue(stored.contains(Quad.create(Trellis.PreferUserManaged, id(CONTAINER), DC.relation,
                            id(CONTAINER + "/"))));
        }
    }

    @Test
    void testUpdateIgnoresServerManagedTriples() {
        final String triples = "<> a <" + LDP.BasicContainer.getURI() + "> ; <" + LDP.contains.getURI()
            + "> <http://example.com/member> .";
        try (final Response res = request(DOCUMENT + "/description").put(Entity.entity(triples, TURTLE))) {
            assertEquals(204, res.getStatus());
        }
        try (final Response res = request(DOCUMENT + "/description")
                .method("PATCH", Entity.entity("INSERT DATA { " + triples + " }", SPARQL_UPDATE))) {
            assertEquals(204, res.getStatus());
        }
        assertTrue(stored.stream().noneMatch(q -> q.getPredicate().equals(LDP.contains)
                    || q.getObject().equals(LDP.BasicContainer)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", ""})
    void testReplaceBinary(final String type) {
        final Resource before = resourceService.get(id(BINARY));
        when(before.getMetadataGraphNames()).thenReturn(Set.of(Trellis.PreferAudit));
        final LwsAddressing addressing = new LwsAddressing(SINGLE, "storage", Map.of());
        final TrellisRequest request = mock(TrellisRequest.class);
        when(request.getMethod()).thenReturn("PUT");
        when(request.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        // The test client always sends a Content-Type header
        when(request.getContentType()).thenReturn(type.isEmpty() ? null : type);
        final RequestContext context = new RequestContext(request, bundler, addressing,
                addressing.parse("/" + BINARY).orElseThrow(), getBaseUri().toString(), false);
        final InputStream body = new ByteArrayInputStream("{}".getBytes(UTF_8));
        try (final Response res = updateHandler(false).replace(context, body)) {
            assertEquals(204, res.getStatus());
        }

        final Metadata metadata = verifyReplaced(BINARY);
        assertEquals(LDP.NonRDFSource, metadata.getInteractionModel());
        assertEquals(Optional.of(id(CONTAINER)), metadata.getContainer());
        final BinaryMetadata content = metadata.getBinary().orElseThrow();
        assertEquals(createURI("file:///new"), content.getIdentifier());
        assertEquals(Optional.of(type.isEmpty() ? "text/plain" : type), content.getMimeType());
        assertEquals(Optional.of(2L), content.getSize());
        assertEquals(Set.of(Quad.create(Trellis.PreferUserManaged, id(BINARY), DC.title, TITLE)), stored);
        verifyUpdateNotification(uri(BINARY));

        final InOrder order = inOrder(binaryService, resourceService);
        order.verify(binaryService).setContent(any(), any());
        order.verify(resourceService).touch(id(BINARY));
        order.verify(resourceService).replace(any(), any());
        verify(binaryService, never()).purgeContent(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", TURTLE, JSON_LD})
    void testReplaceBinaryRequest(final String type) {
        // The content can have any media type, and it does not have to be valid
        try (final Response res = request(BINARY).put(Entity.entity("Not  valid", type))) {
            assertEquals(204, res.getStatus());
        }
        assertEquals(Optional.of(type), verifyReplaced(BINARY).getBinary().flatMap(BinaryMetadata::getMimeType));
        assertEquals("Not  valid", storedContent);
    }

    @Test
    void testReplaceBinaryFailure() {
        doThrow(new TrellisRuntimeException("Expected")).when(resourceService).replace(any(), any());
        try (final Response res = request(BINARY).put(Entity.entity("New", "text/plain"))) {
            assertEquals(500, res.getStatus());
        }
        verify(binaryService).purgeContent(createURI("file:///new"));
        verify(binaryService, never()).purgeContent(BINARY_ID);
        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @CsvSource({DOCUMENT + "/description,PUT", DOCUMENT + "/description,PATCH", BINARY + ",PUT"})
    void testUpdateConcurrentDelete(final String path, final String method) {
        final Node identifier = id(path.replace("/description", ""));
        doAnswer(inv -> {
            when(resourceService.get(identifier)).thenAnswer(get -> DELETED_RESOURCE);
            return null;
        }).when(resourceService).touch(identifier);
        try (final Response res = update(path, method)) {
            assertEquals(410, res.getStatus());
        }
        verify(resourceService, never()).replace(any(), any());
        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @CsvSource({DOCUMENT + "/description,PUT", DOCUMENT + "/description,PATCH", BINARY + ",PUT"})
    void testUpdateConcurrentChange(final String path, final String method) {
        final String identifier = path.replace("/description", "");
        doAnswer(inv -> {
            final Resource before = resourceService.get(id(identifier));
            final Resource changed = add(identifier, before.getInteractionModel(), List.of(
                        Quad.create(Trellis.PreferUserManaged, id(identifier), DC.subject, TITLE)));
            final Optional<BinaryMetadata> metadata = before.getBinaryMetadata();
            when(changed.getBinaryMetadata()).thenReturn(metadata);
            return null;
        }).when(resourceService).touch(id(identifier));
        try (final Response res = update(path, method)) {
            assertEquals(409, res.getStatus());
        }
        verify(resourceService, never()).replace(any(), any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void testUpdateConcurrentBinaryChange() {
        doAnswer(inv -> {
            final Resource changed = add(BINARY, LDP.NonRDFSource, List.of(
                        Quad.create(Trellis.PreferUserManaged, id(BINARY), DC.title, TITLE)));
            when(changed.getBinaryMetadata())
                .thenReturn(Optional.of(BinaryMetadata.builder(createURI("file:///other")).build()));
            return null;
        }).when(resourceService).touch(id(BINARY));
        try (final Response res = update(BINARY, "PUT")) {
            assertEquals(409, res.getStatus());
        }
        verify(resourceService, never()).replace(any(), any());
        // Only the new content is removed
        verify(binaryService).purgeContent(createURI("file:///new"));
        verify(binaryService, never()).purgeContent(createURI("file:///other"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        BINARY + "/description | PUT | text/plain | 415",
        BINARY + "/description | PUT | application/ld+json | 415",
        CONTAINER + "/description | PUT | application/ld+json | 415",
        BINARY + "/description | PUT | text/turtle | 400",
        BINARY + "/description | PATCH | text/turtle | 415",
        BINARY + "/description | PATCH | application/json-patch+json | 415",
        BINARY + "/description | PATCH | application/sparql-update | 400"})
    void testUpdateInvalid(final String path, final String method, final String type, final int status) {
        try (final Response res = request(path).method(method, Entity.entity("Not valid", type))) {
            assertEquals(status, res.getStatus());
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @ValueSource(strings = {"LOAD <http://localhost/data>", "LOAD SILENT <file:///data.ttl>"})
    void testPatchCannotLoad(final String command) {
        try (final Response res = request(DOCUMENT + "/description")
                .method("PATCH", Entity.entity(command, SPARQL_UPDATE))) {
            assertEquals(400, res.getStatus());
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void testUpdateConstraintViolation(final String method) {
        when(constraintService.constrainedBy(any(), any(), any())).thenAnswer(inv ->
                Stream.of(new ConstraintViolation(Trellis.InvalidProperty,
                        Triple.create(inv.getArgument(0), DC.title, TITLE))));
        try (final Response res = update(DOCUMENT + "/description", method)) {
            assertEquals(409, res.getStatus());
            assertEquals(Set.of(Trellis.InvalidProperty.getURI()), links(res, LDP.constrainedBy.getURI()));
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({DOCUMENT + "/description,PUT", DOCUMENT + "/description,PATCH", BINARY + ",PUT",
        CONTAINER + "/description,PATCH"})
    void testUpdateConditions(final String path, final String method) {
        try (final Response res = updateIfMatch(path, method, "\"other\"")) {
            assertEquals(412, res.getStatus());
        }
        verifyNothingWritten();
        final String etag;
        try (final Response res = request(path).get()) {
            etag = res.getHeaderString("ETag");
        }
        try (final Response res = updateIfMatch(path, method, etag)) {
            assertEquals(204, res.getStatus());
        }
    }

    @Test
    void testPutPreconditionRequired() {
        final LwsAddressing addressing = new LwsAddressing(SINGLE, "storage", Map.of());
        final TrellisRequest request = mock(TrellisRequest.class);
        when(request.getMethod()).thenReturn("PUT");
        when(request.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        final RequestContext context = new RequestContext(request, bundler, addressing,
                addressing.parse("/" + DOCUMENT).orElseThrow(), getBaseUri().toString(), false);
        final UpdateHandler handler = updateHandler(true);
        final InputStream body = InputStream.nullInputStream();
        final ClientErrorException ex = assertThrows(ClientErrorException.class, () -> handler.replace(context, body));
        assertEquals(428, ex.getResponse().getStatus());
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({ROOT + ",PUT,405", ROOT + ",PATCH,405", CONTAINER + ",PUT,405", CONTAINER + ",PATCH,405",
        BINARY + ",PATCH,405", DOCUMENT + "/ext,PUT,405", DOCUMENT + "/ext,PATCH,405",
        DOCUMENT + ",PATCH,405", MISSING + ",PUT,404", MISSING + ",PATCH,404",
        DELETED + ",PUT,410", DELETED + ",PATCH,410", ROOT + "acl,PUT,404", CONTAINER + "/acl,PATCH,404"})
    void testUpdateNotAllowed(final String path, final String method, final int status) {
        try (final Response res = update(path, method)) {
            assertEquals(status, res.getStatus());
            assertEquals(status == 405, res.getHeaderString(ALLOW) != null);
        }
        verifyNothingWritten();
    }

    @Test
    void testDelete() {
        try (final Response res = request(BINARY).delete()) {
            assertEquals(204, res.getStatus());
        }
        final ArgumentCaptor<Metadata> metadata = ArgumentCaptor.forClass(Metadata.class);
        verify(resourceService).delete(metadata.capture());
        assertEquals(id(BINARY), metadata.getValue().getIdentifier());
        assertEquals(Optional.of(id(CONTAINER)), metadata.getValue().getContainer());
        verify(resourceService).add(eq(id(BINARY)), any());
        verify(resourceService).touch(id(CONTAINER));
        verifyNotifications(uri(BINARY), AS.Delete, uri(CONTAINER));
        // By default, the content stays
        verify(binaryService, never()).purgeContent(any());
    }

    @Test
    void testDeleteAndPurgeBinary() {
        final LwsAddressing addressing = new LwsAddressing(SINGLE, "storage", Map.of());
        final LwsPath path = addressing.parse("/" + BINARY).orElseThrow();
        final TrellisRequest request = mock(TrellisRequest.class);
        when(request.getMethod()).thenReturn("DELETE");
        when(request.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        final RequestContext context = new RequestContext(request, bundler, addressing, path,
                getBaseUri().toString(), false);
        final DeleteHandler handler = new DeleteHandler(true);
        handler.resourceService = resourceService;
        handler.binaryService = binaryService;
        handler.recorder = changeRecorder();
        try (final Response res = handler.delete(context)) {
            assertEquals(204, res.getStatus());
        }
        final InOrder order = inOrder(binaryService, resourceService);
        order.verify(resourceService).delete(any());
        order.verify(binaryService).purgeContent(BINARY_ID);
    }

    @Test
    void testDeleteEmptyContainer() {
        try (final Response res = request(EMPTY).delete()) {
            assertEquals(204, res.getStatus());
        }
        verify(resourceService).delete(any());
        verifyNotifications(uri(EMPTY), AS.Delete, uri(ROOT));
    }

    @Test
    void testDeleteContainerWithMembers() {
        try (final Response res = request(CONTAINER).delete()) {
            assertEquals(409, res.getStatus());
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({EMPTY + ",204", BINARY + ",204", CONTAINER + ",409"})
    void testDeleteDepthZero(final String path, final int status) {
        try (final Response res = request(path).header("Depth", "0").delete()) {
            assertEquals(status, res.getStatus());
        }
        verify(resourceService, times(status == 204 ? 1 : 0)).delete(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "-1", "00", "none", "0, infinity", ""})
    void testDeleteInvalidDepth(final String depth) {
        try (final Response res = request(EMPTY).header("Depth", depth).delete()) {
            assertEquals(400, res.getStatus());
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({CONTAINER + ",infinity", EMPTY + ",infinity", BINARY + ",infinity", CONTAINER + ",Infinity"})
    void testDeleteRecursive(final String path, final String depth) {
        final URI location;
        try (final Response res = request(path).header("Depth", depth).delete()) {
            assertEquals(202, res.getStatus());
            assertFalse(res.hasEntity());
            location = res.getLocation();
            assertTrue(location.toString().matches(uri("operations/") + UUID_PATTERN), location.toString());
        }
        final DeletionJob job = jobs.get(UUID.fromString(location.getPath().substring("/operations/".length())))
            .orElseThrow();
        assertEquals(id(path), job.target());
        assertEquals(Trellis.AnonymousAgent, job.agent());
        assertEquals(Optional.empty(), job.delegatedBy());
        assertEquals(getBaseUri().toString(), job.baseUrl());
        verify(jobEvents).fire(job);
        // The request itself does not delete anything
        verify(resourceService, never()).delete(any());
        verifyNoInteractions(notificationService);

        try (final Response res = request(path).header("Depth", depth).delete()) {
            assertEquals(202, res.getStatus());
            assertEquals(location, res.getLocation());
        }
    }

    @Test
    void testDeleteRecursiveOtherAgent() {
        final DeletionJob job = jobs.create(id(CONTAINER), OTHER_AGENT, null, null, getBaseUri().toString());
        try (final Response res = request(CONTAINER).header("Depth", "infinity").delete()) {
            assertEquals(409, res.getStatus());
            assertNull(res.getLocation());
        }
        try (final Response res = request("operations/" + job.identifier()).get()) {
            assertEquals(404, res.getStatus());
        }
        verifyNoInteractions(jobEvents);

        // An administrator can read every status
        final LwsAddressing addressing = new LwsAddressing(SINGLE, "storage", Map.of());
        final TrellisRequest request = mock(TrellisRequest.class);
        final SecurityContext security = mock(SecurityContext.class);
        final MultivaluedHashMap<String, String> headers = new MultivaluedHashMap<>();
        headers.putSingle("Depth", "infinity");
        when(request.getMethod()).thenReturn("DELETE");
        when(request.getHeaders()).thenReturn(headers);
        when(request.getSecurityContext()).thenReturn(security);
        final JsonWebToken token = mock(JsonWebToken.class);
        when(token.getName()).thenReturn("https://example.com/admin");
        when(token.getClaim("client_id")).thenReturn("https://app.example/id");
        when(security.getUserPrincipal()).thenReturn(token);
        when(security.isUserInRole(TrellisRoles.ADMIN)).thenReturn(true);
        final DeleteHandler handler = new DeleteHandler(false);
        handler.jobService = jobService;
        handler.jobEvents = jobEvents;
        try (final Response res = handler.delete(new RequestContext(request, bundler, addressing,
                        addressing.parse("/" + CONTAINER).orElseThrow(), getBaseUri().toString(), false))) {
            assertEquals(202, res.getStatus());
            assertEquals(uri("operations/" + job.identifier()), res.getLocation().toString());
        }
        verify(jobService).create(id(CONTAINER), Trellis.AdministratorAgent, createURI("https://example.com/admin"),
                "https://app.example/id", getBaseUri().toString());
    }

    @Test
    void testDeleteRecursiveConditions() {
        final EntityTag listing;
        try (final Response res = listingRequest(CONTAINER).get()) {
            listing = res.getEntityTag();
        }
        final EntityTag own = RequestContext.getEntityTag(resourceService.get(id(CONTAINER)));
        assertNotEquals(own, listing);
        final EntityTag other = new EntityTag("other");
        for (final String tag : List.of(listing.toString(), own.toString(), other + ", " + listing, "*")) {
            assertEquals(202, deleteRecursively(CONTAINER, IF_MATCH, tag), tag);
        }
        assertEquals(412, deleteRecursively(CONTAINER, IF_MATCH, other.toString()));
        assertEquals(412, deleteRecursively(CONTAINER, IF_MATCH, "W/" + listing));
        assertEquals(412, deleteRecursively(CONTAINER, IF_NONE_MATCH, listing.toString()));
        assertEquals(202, deleteRecursively(CONTAINER, IF_NONE_MATCH, other.toString()));
        assertEquals(412, deleteRecursively(BINARY, IF_MATCH, other.toString()));
        assertEquals(202, deleteRecursively(BINARY, IF_MATCH,
                    RequestContext.getEntityTag(resourceService.get(id(BINARY))).toString()));

        // A change of a member also changes the listing
        final String date = "Wed, 31 May 2017 20:32:09 GMT";
        assertEquals(202, deleteRecursively(CONTAINER, IF_UNMODIFIED_SINCE, date));
        members.put(id(CONTAINER), List.of(new ContainerMember(id(BINARY), LDP.NonRDFSource,
                        MODIFIED.plusSeconds(5), Optional.of(DOCUMENT_METADATA))));
        assertEquals(412, deleteRecursively(CONTAINER, IF_UNMODIFIED_SINCE, date));
        assertEquals(412, deleteRecursively(CONTAINER, IF_MATCH, listing.toString()));
    }

    private int deleteRecursively(final String path, final String header, final String value) {
        try (final Response res = request(path).header("Depth", "infinity").header(header, value).delete()) {
            return res.getStatus();
        }
    }

    @Test
    void testOperationStatus() {
        final String path = "operations/"
            + jobs.create(id(CONTAINER), Trellis.AnonymousAgent, null, null, getBaseUri().toString()).identifier();
        try (final Response res = request(path).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(MediaType.APPLICATION_JSON_TYPE, res.getMediaType());
            assertEquals("no-store", res.getHeaderString("Cache-Control"));
            assertEquals("GET,HEAD,OPTIONS", res.getHeaderString(ALLOW));
            final JsonObject json = json(res);
            assertEquals(Set.of("id", "target", "state", "checked", "deleted", "created"), json.keySet());
            assertEquals(uri(path), json.getString("id"));
            assertEquals(uri(CONTAINER), json.getString("target"));
            assertEquals("pending", json.getString("state"));
            assertDoesNotThrow(() -> Instant.parse(json.getString("created")));
        }

        final DeletionJob claimed = jobs.claim(Duration.ofMinutes(1)).orElseThrow();
        jobs.recordProgress(claimed, 7, 3);
        jobs.fail(claimed, "Not allowed");
        try (final Response res = request(path).get()) {
            final JsonObject json = json(res);
            assertEquals("failed", json.getString("state"));
            assertEquals(7, json.getInt("checked"));
            assertEquals(3, json.getInt("deleted"));
            assertDoesNotThrow(() -> Instant.parse(json.getString("finished")));
            assertEquals(Json.createObjectBuilder().add("type", "about:blank").add("detail", "Not allowed").build(),
                    json.getJsonObject("error"));
        }
        try (final Response res = request(path).head()) {
            assertEquals(200, res.getStatus());
            assertFalse(res.hasEntity());
        }
        try (final Response res = request(path).options()) {
            assertEquals(204, res.getStatus());
            assertEquals("GET,HEAD,OPTIONS", res.getHeaderString(ALLOW));
        }
        try (final Response res = request(path).accept(TURTLE).get()) {
            assertEquals(406, res.getStatus());
        }
        try (final Response res = request(path).delete()) {
            assertEquals(405, res.getStatus());
            assertEquals(Set.of("GET", "HEAD", "OPTIONS"), res.getAllowedMethods());
        }
        try (final Response res = request(path).post(Entity.text(CONTENT))) {
            assertEquals(405, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "OPTIONS"})
    void testUnknownOperation(final String method) {
        try (final Response res = request("operations/" + uuid(MISSING)).method(method)) {
            assertEquals(404, res.getStatus());
        }
    }

    @Test
    void testOperationOtherStorage() {
        final String tenant = uuid(MISSING) + "/";
        final DeletionJob job = jobs.create(id(tenant + CONTAINER), Trellis.AnonymousAgent, null, null,
                getBaseUri().toString());
        final LwsAddressing addressing = new LwsAddressing(MULTI, "storage", Map.of());
        final TrellisRequest request = mock(TrellisRequest.class);
        when(request.getAcceptableMediaTypes()).thenReturn(List.of(MediaType.WILDCARD_TYPE));
        final OperationHandler handler = new OperationHandler();
        handler.jobService = jobService;
        final String path = "operations/" + job.identifier();
        try (final Response res = handler.get(new RequestContext(request, bundler, addressing,
                        addressing.parse(tenant + path).orElseThrow(), getBaseUri().toString(), false))) {
            assertEquals(200, res.getStatus());
        }
        final RequestContext other = new RequestContext(request, bundler, addressing,
                addressing.parse(uuid(BINARY) + "/" + path).orElseThrow(), getBaseUri().toString(), false);
        assertThrows(NotFoundException.class, () -> handler.get(other));
    }

    @ParameterizedTest
    @CsvSource({ROOT + ",405", MISSING + ",404", DELETED + ",410"})
    void testDeleteRecursiveNotAllowed(final String path, final int status) {
        try (final Response res = request(path).header("Depth", "infinity").delete()) {
            assertEquals(status, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testDeleteStorageConflict() {
        doThrow(new StorageConflictException("Expected")).when(resourceService).delete(any());
        try (final Response res = request(EMPTY).delete()) {
            assertEquals(409, res.getStatus());
        }
        verifyNoInteractions(notificationService);
    }

    @Test
    void testWriteStorageConflict() {
        doThrow(new StorageConflictException("Expected")).when(resourceService).create(any(), any());
        doThrow(new StorageConflictException("Expected")).when(resourceService).replace(any(), any());
        try (final Response res = request(ROOT).post(Entity.entity(CONTENT, "text/plain"))) {
            assertEquals(409, res.getStatus());
        }
        try (final Response res = request(DOCUMENT).put(Entity.entity(CONTENT, "text/plain"))) {
            assertEquals(409, res.getStatus());
        }
        final Entity<String> patch = Entity.entity("INSERT DATA { <> <http://purl.org/dc/terms/title> \"title\" }",
                "application/sparql-update");
        try (final Response res = request(DOCUMENT + "/description").method("PATCH", patch)) {
            assertEquals(409, res.getStatus());
        }
        verifyNoInteractions(notificationService);
    }

    @Test
    void testDeleteConditions() {
        try (final Response res = request(EMPTY).header(IF_MATCH, "\"other\"").delete()) {
            assertEquals(412, res.getStatus());
        }
        verifyNothingWritten();
        final String etag;
        try (final Response res = request(EMPTY).get()) {
            etag = res.getHeaderString("ETag");
        }
        try (final Response res = request(EMPTY).header(IF_MATCH, etag).delete()) {
            assertEquals(204, res.getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource({ROOT + ",405", CONTAINER + "/description,405", DOCUMENT + "/ext,405", MISSING + ",404",
        DELETED + ",410", ROOT + "acl,404"})
    void testDeleteNotAllowed(final String path, final int status) {
        try (final Response res = request(path).delete()) {
            assertEquals(status, res.getStatus());
            assertEquals(status == 405, res.getHeaderString(ALLOW) != null);
        }
        verifyNothingWritten();
    }

    @Test
    void testVersionsAreOffByDefault() {
        addVersions(DOCUMENT, LDP.NonRDFSource);
        for (final String path : List.of("/timemap", FIRST_PATH)) {
            try (final Response get = request(DOCUMENT + path).get();
                    final Response options = request(DOCUMENT + path).options()) {
                assertEquals(404, get.getStatus());
                assertEquals(404, options.getStatus());
            }
        }
        try (final Response res = requestAt(DOCUMENT, "Wed, 31 May 2017 20:25:00 GMT")) {
            assertEquals(200, res.getStatus());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertNull(res.getHeaderString(MEMENTO_DATETIME));
            assertEquals(Set.of("describedby", "linkset", STORAGE_LINK, "type", "up"),
                    res.getLinks().stream().map(l -> l.getRel()).collect(Collectors.toSet()));
        }
        try (final Response res = update(DOCUMENT, "PUT")) {
            assertEquals(204, res.getStatus());
        }
        try (final Response res = request(ROOT).post(Entity.entity(NEW_TITLE, TURTLE))) {
            assertEquals(201, res.getStatus());
        }
        verifyNoInteractions(mementoService);
    }

    @ParameterizedTest
    @CsvSource({DOCUMENT + ",PUT", DOCUMENT + "/description,PATCH", BINARY + ",PUT", BINARY + "/description,PUT",
        CONTAINER + "/description,PATCH"})
    void testUpdateStoresVersion(final String path, final String method) {
        turnOnVersions();
        try (final Response res = update(path, method)) {
            assertEquals(204, res.getStatus());
        }
        final Node id = id(path.replace("/description", ""));
        final InOrder order = inOrder(resourceService, mementoService);
        order.verify(resourceService).replace(any(), any());
        order.verify(mementoService).put(resourceService, id);
    }

    @Test
    void testCreateStoresVersion() {
        turnOnVersions();
        try (final Response res = request(ROOT).post(Entity.entity(NEW_TITLE, TURTLE))) {
            assertEquals(201, res.getStatus());
            final InOrder order = inOrder(resourceService, mementoService);
            order.verify(resourceService).create(any(), any());
            order.verify(mementoService).put(resourceService, createdId(res, ROOT));
        }
        // There is no new version of the container
        verify(mementoService).put(any(), any());
    }

    @Test
    void testStoreVersionFailure() {
        turnOnVersions();
        doThrow(new TrellisRuntimeException("Expected")).when(mementoService).put(any(), any());
        try (final Response res = update(DOCUMENT, "PUT")) {
            assertEquals(204, res.getStatus());
        }
        verifyUpdateNotification(uri(DOCUMENT));
    }

    @Test
    void testFailedUpdateStoresNoVersion() {
        turnOnVersions();
        try (final Response res = updateIfMatch(DOCUMENT, "PUT", "\"other\"")) {
            assertEquals(412, res.getStatus());
        }
        verify(mementoService, never()).put(any(), any());
    }

    @Test
    void testVersionLinks() {
        turnOnVersions();
        addVersions(DOCUMENT, LDP.NonRDFSource);
        try (final Response res = request(DOCUMENT).get()) {
            assertEquals(200, res.getStatus());
            assertEquals("Accept,Origin,Accept-Datetime", res.getHeaderString(VARY));
            assertNull(res.getHeaderString(MEMENTO_DATETIME));
            assertVersionLinks(res, DOCUMENT);
            assertEquals(Set.of(uri(DOCUMENT + "/description")), links(res, "describedby"));
        }
        try (final Response res = request(DOCUMENT + "/ext").get()) {
            assertEquals(200, res.getStatus());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertTrue(links(res, "timemap").isEmpty());
        }
    }

    @Test
    void testResourceWithoutVersions() {
        turnOnVersions();
        when(mementoService.mementos(any())).thenReturn(new TreeSet<>());
        try (final Response res = request(DOCUMENT).get()) {
            assertEquals(200, res.getStatus());
            assertTrue(links(res, "timemap").isEmpty());
            assertTrue(links(res, "timegate").isEmpty());
        }
        try (final Response res = request(DOCUMENT + "/timemap").get()) {
            assertEquals(404, res.getStatus());
        }
        try (final Response res = requestAt(DOCUMENT, "Wed, 31 May 2017 20:25:00 GMT")) {
            assertEquals(406, res.getStatus());
        }
    }

    @Test
    void testTimeMap() {
        turnOnVersions();
        addVersions(DOCUMENT, LDP.NonRDFSource);
        try (final Response res = request(DOCUMENT + "/timemap").get()) {
            assertEquals(200, res.getStatus());
            assertEquals("application/link-format", res.getMediaType().toString());
            assertEquals("GET,HEAD,OPTIONS", res.getHeaderString(ALLOW));
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertVersionLinks(res, DOCUMENT);
            final String body = res.readEntity(String.class);
            assertTrue(body.contains("<" + uri(DOCUMENT + FIRST_PATH) + ">"));
            assertTrue(body.contains("<" + uri(DOCUMENT + LAST_PATH) + ">"));
        }
        try (final Response res = request(DOCUMENT + "/timemap").header(ACCEPT, TURTLE).get()) {
            assertEquals(200, res.getStatus());
            assertTrue(res.getMediaType().isCompatible(MediaType.valueOf(TURTLE)));
            assertFalse(triples(res, DOCUMENT).isEmpty());
        }
    }

    @Test
    void testContainerVersion() {
        turnOnVersions();
        addVersions(CONTAINER, LDP.BasicContainer);
        final String prefer = "return=representation; include=\"" + Trellis.PreferAccessControl.getURI() + " "
            + Trellis.PreferAudit.getURI() + " " + EXTENSION_GRAPH.getURI() + "\"";
        for (final String value : List.of("return=minimal", prefer)) {
            try (final Response res = request(CONTAINER + FIRST_PATH).header(PREFER, value).get()) {
                assertEquals(200, res.getStatus());
                assertEquals("GET,HEAD,OPTIONS", res.getHeaderString(ALLOW));
                assertEquals("Accept,Origin,Prefer", res.getHeaderString(VARY));
                assertEquals("Wed, 31 May 2017 20:20:00 GMT", res.getHeaderString(MEMENTO_DATETIME));
                assertEquals(FIRST_VERSION, res.getLastModified().toInstant());
                assertVersionLinks(res, CONTAINER);
                assertEquals(Set.of(uri(CONTAINER + LAST_PATH)), links(res, "next"));
                assertContainerTypes(res);
                // Versions are stored with every graph, but only the graphs of the resource itself are returned
                assertEquals(Set.of(Triple.create(url(CONTAINER), DC.title, createLiteralString("Old title"))),
                        triples(res, CONTAINER));
            }
        }
    }

    @Test
    void testBinaryVersion() {
        turnOnVersions();
        final Resource version = addVersions(BINARY, LDP.NonRDFSource);
        final Node content = createURI("file:///old");
        final Binary old = mock(Binary.class);
        when(version.getBinaryMetadata())
            .thenReturn(Optional.of(BinaryMetadata.builder(content).mimeType("text/csv").build()));
        when(binaryService.get(content)).thenReturn(old);
        when(old.getContent()).thenAnswer(inv -> new ByteArrayInputStream("old".getBytes(UTF_8)));
        try (final Response res = request(BINARY + FIRST_PATH).get()) {
            assertEquals(200, res.getStatus());
            assertEquals("text/csv", res.getMediaType().toString());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals("old", res.readEntity(String.class));
            assertVersionLinks(res, BINARY);
        }
        try (final Response res = request(BINARY).get()) {
            assertEquals("Accept,Origin,Accept-Datetime", res.getHeaderString(VARY));
            assertEquals(CONTENT, res.readEntity(String.class));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Wed, 31 May 2017 20:32:09 GMT | " + LAST_PATH,
        "Wed, 31 May 2017 20:32:08 GMT | " + FIRST_PATH,
        "Wed, 31 May 2017 20:20:00 GMT | " + FIRST_PATH,
        "Fri, 01 Jan 2010 00:00:00 GMT | " + FIRST_PATH,
        "Wed, 01 Jan 2020 00:00:00 GMT | " + LAST_PATH})
    void testTimeGate(final String datetime, final String expected) {
        turnOnVersions();
        addVersions(DOCUMENT, LDP.NonRDFSource);
        try (final Response res = requestAt(DOCUMENT, datetime)) {
            assertEquals(302, res.getStatus());
            assertEquals(uri(DOCUMENT + expected), res.getLocation().toString());
            assertTrue(res.getHeaderString(VARY).contains(ACCEPT_DATETIME));
            assertEquals(Set.of(uri("")), links(res, STORAGE_LINK));
            assertVersionLinks(res, DOCUMENT);
        }
    }

    @Test
    void testInvalidAcceptDatetime() {
        turnOnVersions();
        addVersions(DOCUMENT, LDP.NonRDFSource);
        try (final Response res = requestAt(DOCUMENT, "yesterday")) {
            assertEquals(400, res.getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource({DOCUMENT + "/versions/1496262001,404", MISSING + FIRST_PATH + ",404", MISSING + "/timemap,404",
        DELETED + FIRST_PATH + ",410", DELETED + "/timemap,410", DOCUMENT + "/linkset/versions/1496262729,404"})
    void testVersionNotFound(final String path, final int status) {
        turnOnVersions();
        // The storage layer returns the nearest version, but each version has only one URL
        final Resource version = addVersions(DOCUMENT, LDP.NonRDFSource);
        when(mementoService.get(any(), any())).thenReturn(version);
        try (final Response res = request(path).get()) {
            assertEquals(status, res.getStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/timemap", FIRST_PATH})
    void testVersionsAreReadOnly(final String path) {
        turnOnVersions();
        addVersions(DOCUMENT, LDP.NonRDFSource);
        for (final String method : List.of("PUT", "PATCH")) {
            try (final Response res = update(DOCUMENT + path, method)) {
                assertEquals(405, res.getStatus());
            }
        }
        try (final Response post = request(DOCUMENT + path).post(Entity.entity(NEW_TITLE, TURTLE));
                final Response delete = request(DOCUMENT + path).delete();
                final Response options = request(DOCUMENT + path).options()) {
            assertEquals(405, post.getStatus());
            assertEquals(405, delete.getStatus());
            assertEquals(204, options.getStatus());
            assertEquals("GET,HEAD,OPTIONS", options.getHeaderString(ALLOW));
        }
        verifyNothingWritten();
    }

    private static void turnOnVersions() {
        System.setProperty(CONFIG_HTTP_VERSIONING, "true");
    }

    /**
     * Add an old version of a resource, and one that is the same as the resource.
     */
    private Resource addVersions(final String path, final Node model) {
        final Resource current = resourceService.get(id(path));
        final Resource version = newResource(path, model, FIRST_VERSION, List.of(
                Quad.create(Trellis.PreferUserManaged, id(path), DC.title, createLiteralString("Old title")),
                Quad.create(Trellis.PreferAudit, id(path), DC.creator, id("agent")),
                Quad.create(Trellis.PreferAccessControl, id(path), ACL.mode, ACL.Read),
                Quad.create(EXTENSION_GRAPH, id(path), DC.subject, TITLE)));
        final Optional<BinaryMetadata> metadata = current.getBinaryMetadata();
        when(version.getBinaryMetadata()).thenReturn(metadata);
        when(mementoService.mementos(id(path))).thenReturn(new TreeSet<>(Set.of(FIRST_VERSION, MODIFIED)));
        when(mementoService.get(id(path), FIRST_VERSION)).thenReturn(version);
        when(mementoService.get(id(path), MODIFIED)).thenReturn(current);
        return version;
    }

    private void assertVersionLinks(final Response res, final String path) {
        assertEquals(Set.of(uri(path)), links(res, "original"));
        assertEquals(Set.of(uri(path)), links(res, "timegate"));
        assertEquals(Set.of(uri(path + "/timemap")), links(res, "timemap"));
        assertEquals(Set.of(uri(path + FIRST_PATH)), links(res, "first"));
        assertEquals(Set.of(uri(path + LAST_PATH)), links(res, "last"));
    }

    private Response requestAt(final String path, final String datetime) {
        return client().target(getBaseUri()).path(path).property(ClientProperties.FOLLOW_REDIRECTS, false).request()
            .header(ACCEPT_DATETIME, datetime).get();
    }

    private UpdateHandler updateHandler(final boolean preconditionRequired) {
        final UpdateHandler handler = new UpdateHandler(preconditionRequired, UpdateHandler.DEFAULT_LINKSET_MAX_LENGTH);
        handler.resourceService = resourceService;
        handler.ioService = ioService;
        handler.recorder = changeRecorder();
        return handler;
    }

    private ChangeRecorder changeRecorder() {
        final ChangeRecorder recorder = new ChangeRecorder();
        recorder.resourceService = resourceService;
        recorder.auditService = auditService;
        recorder.notificationService = notificationService;
        recorder.mementoService = mementoService;
        recorder.addressing = new LwsAddressing(SINGLE, "storage", Map.of());
        return recorder;
    }

    private Metadata verifyCreated(final String parent) {
        final ArgumentCaptor<Metadata> metadata = ArgumentCaptor.forClass(Metadata.class);
        verify(resourceService).create(metadata.capture(), any());
        final Node identifier = metadata.getValue().getIdentifier();
        assertEquals(Optional.of(id(parent)), metadata.getValue().getContainer());
        verify(resourceService).touch(id(parent));
        verify(resourceService).add(eq(identifier), any());
        return metadata.getValue();
    }

    private void verifyNotifications(final String url, final Node activity, final String parent) {
        final ArgumentCaptor<Notification> notifications = ArgumentCaptor.forClass(Notification.class);
        verify(notificationService, times(2)).emit(notifications.capture());
        final Notification first = notifications.getAllValues().get(0);
        assertEquals(Optional.of(createURI(url)), first.getObject());
        assertTrue(first.getTypes().contains(activity));
        assertTrue(first.getObjectTypes().contains(LDP.Resource));
        assertTrue(Collections.disjoint(first.getObjectTypes(), Set.of(LDP.RDFSource, LDP.NonRDFSource)));
        final Notification second = notifications.getAllValues().get(1);
        assertEquals(Optional.of(createURI(parent)), second.getObject());
        assertTrue(second.getTypes().contains(AS.Update));
    }

    private Metadata verifyReplaced(final String path) {
        final ArgumentCaptor<Metadata> metadata = ArgumentCaptor.forClass(Metadata.class);
        final InOrder order = inOrder(resourceService);
        order.verify(resourceService).touch(id(path));
        order.verify(resourceService).replace(metadata.capture(), any());
        order.verify(resourceService).add(eq(id(path)), any());
        verify(resourceService, never()).create(any(), any());
        assertEquals(id(path), metadata.getValue().getIdentifier());
        assertEquals(Optional.of(Trellis.AnonymousAgent), metadata.getValue().getAgent());
        return metadata.getValue();
    }

    private void verifyUpdateNotification(final String url) {
        final ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
        verify(notificationService).emit(notification.capture());
        assertEquals(Optional.of(createURI(url)), notification.getValue().getObject());
        assertTrue(notification.getValue().getTypes().contains(AS.Update));
    }

    private void verifyNothingWritten() {
        verify(resourceService, never()).create(any(), any());
        verify(resourceService, never()).replace(any(), any());
        verify(resourceService, never()).delete(any());
        verify(resourceService, never()).touch(any());
        verify(binaryService, never()).setContent(any(), any());
        verifyNoInteractions(notificationService, jobEvents);
        verify(jobService, never()).create(any(), any(), any(), any(), any());
    }

    private Node createdId(final Response res, final String parent) {
        assertTrue(res.getLocation().toString().matches(uri(parent) + UUID_PATTERN));
        return id(ROOT + getUuid(res));
    }

    private static String getUuid(final Response res) {
        return uuid(res.getLocation().toString());
    }

    private static String uuid(final String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private Set<Node> membersOf(final Set<Triple> triples, final String path) {
        return triples.stream().filter(t -> t.getPredicate().equals(LDP.contains))
            .peek(t -> assertEquals(url(path), t.getSubject())).map(Triple::getObject).collect(Collectors.toSet());
    }

    /**
     * Get the triples about the container itself: its type and the total number of members.
     */
    private Set<Triple> aboutContainer(final Set<Triple> triples, final String path) {
        return triples.stream().filter(t -> t.getSubject().equals(url(path)))
            .filter(t -> !t.getPredicate().equals(LDP.contains)).collect(Collectors.toSet());
    }

    private static void assertContainerTypes(final Response res) {
        assertEquals(Set.of(LWS_CONTAINER, LDP.BasicContainer.getURI(), LDP.Container.getURI(),
                    LDP.Resource.getURI()), links(res, "type"));
    }

    private static void assertAcceptPost(final Response res) {
        assertEquals("*/*", res.getHeaderString(ACCEPT_POST));
    }

    private static String type(final String name) {
        return "<" + LDP.getNamespace() + name + ">; rel=\"type\"";
    }

    private static List<Quad> audit(final Node identifier) {
        return List.of(Quad.create(Trellis.PreferAudit, identifier, DC.creator, id("agent")));
    }

    private Invocation.Builder request(final String path) {
        return client().target(getBaseUri()).path(path).request();
    }

    private String getLinks(final String path) {
        try (final Response res = request(linksetPath(path)).get()) {
            assertEquals(200, res.getStatus());
            return res.readEntity(String.class);
        }
    }

    private Response putLinks(final String path, final String links) {
        return request(linksetPath(path)).put(Entity.entity(links, LINKSET_JSON));
    }

    private Response patchLinks(final String path, final String patch) {
        return request(linksetPath(path)).method("PATCH", Entity.entity(patch, JSON_PATCH));
    }

    private static String linksetPath(final String path) {
        return path.endsWith("/") ? path + "linkset" : path + "/linkset";
    }

    /**
     * Add links to a linkset with one context.
     */
    private static String addLinks(final String linkset, final String links, final String contexts) {
        final String end = "}]}";
        assertTrue(linkset.endsWith(end));
        return linkset.substring(0, linkset.length() - end.length()) + "," + links + "}"
            + (contexts.isEmpty() ? "" : "," + contexts) + "]}";
    }

    private Response update(final String path, final String method) {
        return updateIfMatch(path, method, null);
    }

    private Response updateIfMatch(final String path, final String method, final String etag) {
        final Entity<String> entity;
        if ("PATCH".equals(method)) {
            entity = Entity.entity(UPDATE_TITLE, SPARQL_UPDATE);
        } else {
            entity = Entity.entity(NEW_TITLE, BINARY.equals(path) ? "text/plain" : TURTLE);
        }
        return request(path).header(IF_MATCH, etag).method(method, entity);
    }

    private String getStatusLine(final String path) throws IOException {
        final URI base = getBaseUri();
        try (final Socket socket = new Socket(base.getHost(), base.getPort());
                final OutputStream out = socket.getOutputStream(); final InputStream in = socket.getInputStream()) {
            out.write(("GET " + path + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n").getBytes(UTF_8));
            out.flush();
            return new String(in.readAllBytes(), UTF_8).lines().findFirst().orElse("");
        }
    }

    private Invocation.Builder listingRequest(final String path) {
        return request(path).header(ACCEPT, JSON_LD);
    }

    private JsonObjectBuilder listing(final String path, final int total) {
        return Json.createObjectBuilder().add("@context", LWS_CONTEXT).add("id", uri(path)).add("type", "Container")
            .add("totalItems", total);
    }

    private JsonObjectBuilder item(final String path, final JsonObjectBuilder representation) {
        return Json.createObjectBuilder().add("id", uri(path)).add("type", "DataResource")
            .add("representations", Json.createArrayBuilder().add(representation))
            .add("modified", "2017-05-31T20:32:09Z");
    }

    private static JsonObject json(final Response res) {
        try (final JsonReader reader = Json.createReader(res.readEntity(InputStream.class))) {
            return reader.readObject();
        }
    }

    private static List<String> itemIds(final JsonObject listing) {
        return listing.getJsonArray("items").getValuesAs(JsonObject.class).stream()
            .map(item -> item.getString("id")).toList();
    }

    private String uri(final String path) {
        return getBaseUri() + path;
    }

    private Node url(final String path) {
        return createURI(uri(path));
    }

    private Set<Triple> triples(final Response res, final String path) {
        final Graph graph = res.getMediaType().isCompatible(MediaType.valueOf(JSON_LD)) ? readJsonLd(json(res))
            : readTurtle(res.readEntity(String.class), path);
        try (final Stream<Triple> triples = graph.stream()) {
            return triples.collect(Collectors.toSet());
        }
    }

    /**
     * Read Turtle or N-Triples, which is a subset of Turtle.
     */
    private Graph readTurtle(final String content, final String path) {
        final Graph graph = GraphMemFactory.createDefaultGraph();
        RDFParser.create().source(new ByteArrayInputStream(content.getBytes(UTF_8)))
            .lang(Lang.TURTLE).base(uri(path)).parse(graph);
        return graph;
    }

    /**
     * Read a listing as JSON-LD, with a local copy of the LWS context in place of the reference to it.
     */
    private Graph readJsonLd(final JsonObject listing) {
        final JsonObject context;
        try (final JsonReader reader = Json.createReader(getClass().getResourceAsStream("lws-context.jsonld"))) {
            context = reader.readObject();
        }
        final String content = Json.createObjectBuilder(listing).add("@context", context.get("@context")).build()
            .toString();
        final Graph graph = GraphMemFactory.createDefaultGraph();
        try (final Stream<Triple> triples = ioService.read(new ByteArrayInputStream(content.getBytes(UTF_8)),
                    Lang.JSONLD, null)) {
            triples.forEach(graph::add);
        }
        return graph;
    }

    private static JsonObjectBuilder href(final String url) {
        return Json.createObjectBuilder().add("href", url);
    }

    private static Set<String> links(final Response res, final String rel) {
        // Response::getLinks can't read parameters that contain a comma, such as dates
        return res.getStringHeaders().getOrDefault(LINK, List.of()).stream()
            .flatMap(header -> LINK_PATTERN.matcher(header).results())
            .filter(link -> List.of(link.group(2).split(" ")).contains(rel))
            .map(link -> link.group(1)).collect(Collectors.toSet());
    }

    private static Node id(final String path) {
        return createURI(TRELLIS_DATA_PREFIX + path);
    }
}

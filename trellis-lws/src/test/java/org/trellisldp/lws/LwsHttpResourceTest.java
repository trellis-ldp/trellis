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
import static jakarta.ws.rs.core.HttpHeaders.LINK;
import static jakarta.ws.rs.core.HttpHeaders.VARY;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.openMocks;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.http.HttpConstants.ACCEPT_POST;
import static org.trellisldp.http.HttpConstants.ACCEPT_RANGES;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;
import static org.trellisldp.http.HttpConstants.PREFER;
import static org.trellisldp.http.HttpConstants.PREFERENCE_APPLIED;
import static org.trellisldp.http.HttpConstants.RANGE;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.GraphMemFactory;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.vocabulary.RDF;
import org.glassfish.hk2.utilities.binding.AbstractBinder;
import org.glassfish.jersey.server.ResourceConfig;
import org.glassfish.jersey.test.JerseyTest;
import org.glassfish.jersey.test.TestProperties;
import org.junit.jupiter.api.AfterAll;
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
import org.trellisldp.api.AuditService;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.ConstraintService;
import org.trellisldp.api.ConstraintViolation;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Notification;
import org.trellisldp.api.NotificationService;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.TrellisRequest;
import org.trellisldp.http.WebApplicationExceptionMapper;
import org.trellisldp.jena.JenaIOService;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LwsHttpResourceTest extends JerseyTest {

    private static final String ROOT = "storage/";
    private static final String CONTAINER = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c01";
    private static final String RDF_SOURCE = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c02";
    private static final String BINARY = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c03";
    private static final String MISSING = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c04";
    private static final String DELETED = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c05";
    private static final String FAILING = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c06";
    private static final String EMPTY = ROOT + "0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c07";
    private static final String UUID_PATTERN = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final String TURTLE = "text/turtle";
    private static final String CONTENT = "Some binary data";
    private static final Instant MODIFIED = Instant.ofEpochSecond(1496262729);
    private static final Node EXTENSION_GRAPH = createURI("http://example.com/Extension");
    private static final Node BINARY_ID = createURI("file:///binary");
    private static final Node TITLE = createLiteralString("A title");

    // The content of the last resource that was created
    private final Set<Quad> created = new HashSet<>();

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
    private ConstraintService constraintService;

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
                bind(new LwsAddressing(Map.of("ext", EXTENSION_GRAPH))).to(LwsAddressing.class);
            }
        });
        return config;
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
        reset(resourceService, binaryService, binary, auditService, notificationService, constraintService);
        when(bundler.getResourceService()).thenReturn(resourceService);
        when(bundler.getBinaryService()).thenReturn(binaryService);
        when(bundler.getIOService()).thenReturn(JenaIOService.newJenaIOService());
        when(bundler.getAuditService()).thenReturn(auditService);
        when(bundler.getNotificationService()).thenReturn(notificationService);
        when(bundler.getConstraintServices()).thenAnswer(inv -> List.of(constraintService));
        when(auditService.creation(any(), any())).thenAnswer(inv -> audit(inv.getArgument(0)));
        when(auditService.deletion(any(), any())).thenAnswer(inv -> audit(inv.getArgument(0)));
        when(constraintService.constrainedBy(any(), any(), any())).thenAnswer(inv -> Stream.empty());

        when(resourceService.getResourceIdentifier(any(), any())).thenCallRealMethod();
        when(resourceService.toExternal(any(), any())).thenCallRealMethod();
        when(resourceService.toInternal(any(), any())).thenCallRealMethod();
        when(resourceService.skolemize(any())).thenCallRealMethod();
        when(resourceService.unskolemize(any())).thenCallRealMethod();
        when(resourceService.get(any())).thenAnswer(inv -> MISSING_RESOURCE);

        created.clear();
        doAnswer(inv -> {
            inv.<DatasetGraph>getArgument(1).find().forEachRemaining(created::add);
            return null;
        }).when(resourceService).create(any(), any());

        // The storage layer adds a slash to the identifiers of containers
        final Node root = id("storage");
        add("storage", LDP.BasicContainer, List.of(
                Quad.create(Trellis.PreferServerManaged, id(ROOT), RDF.type.asNode(), LDP.BasicContainer),
                Quad.create(LDP.PreferContainment, id(ROOT), LDP.contains, id(CONTAINER + "/")),
                Quad.create(LDP.PreferContainment, root, LDP.contains, id(RDF_SOURCE)),
                Quad.create(Trellis.PreferAccessControl, root, ACL.mode, ACL.Read)));
        add(CONTAINER, LDP.BasicContainer, List.of(
                Quad.create(Trellis.PreferServerManaged, id(CONTAINER + "/"), RDF.type.asNode(), LDP.BasicContainer),
                Quad.create(LDP.PreferContainment, id(CONTAINER + "/"), LDP.contains, id(BINARY)),
                Quad.create(Trellis.PreferUserManaged, id(CONTAINER), DC.title, TITLE),
                Quad.create(Trellis.PreferUserManaged, id(CONTAINER), DC.relation, id(CONTAINER + "/"))));
        add(RDF_SOURCE, LDP.RDFSource, List.of(
                Quad.create(Trellis.PreferServerManaged, id(RDF_SOURCE), RDF.type.asNode(), LDP.RDFSource),
                Quad.create(Trellis.PreferUserManaged, id(RDF_SOURCE), DC.title, TITLE),
                Quad.create(Trellis.PreferAudit, id(RDF_SOURCE), DC.creator, id("agent")),
                Quad.create(Trellis.PreferAccessControl, id(RDF_SOURCE), ACL.mode, ACL.Read),
                Quad.create(EXTENSION_GRAPH, id(RDF_SOURCE), DC.subject, TITLE)));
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
        when(binaryService.get(BINARY_ID)).thenReturn(binary);
        when(binary.size()).thenReturn((long) CONTENT.length());
        when(binary.getContent()).thenAnswer(inv -> new ByteArrayInputStream(CONTENT.getBytes(UTF_8)));
        when(binary.getContent(5, 10)).thenAnswer(inv -> new ByteArrayInputStream("binary".getBytes(UTF_8)));
    }

    private Resource add(final String path, final Node model, final List<Quad> quads) {
        final Resource resource = mock(Resource.class);
        when(resource.getIdentifier()).thenReturn(id(path));
        when(resource.getInteractionModel()).thenReturn(model);
        when(resource.getModified()).thenReturn(MODIFIED);
        when(resource.getBinaryMetadata()).thenReturn(Optional.empty());
        when(resource.getRevision()).thenCallRealMethod();
        when(resource.stream()).thenAnswer(inv -> quads.stream());
        when(resource.stream(any(Node.class))).thenCallRealMethod();
        when(resource.stream(anyCollection())).thenCallRealMethod();
        when(resourceService.get(id(path))).thenAnswer(inv -> resource);
        return resource;
    }

    @Test
    void testRootContainer() {
        try (final Response res = request(ROOT).get()) {
            assertEquals(200, res.getStatus());
            assertTrue(res.getMediaType().isCompatible(MediaType.valueOf(TURTLE)));
            assertEquals("GET,HEAD,OPTIONS,POST", res.getHeaderString(ALLOW));
            assertAcceptPost(res);
            assertEquals(MODIFIED, res.getLastModified().toInstant());
            assertEquals("Accept,Origin,Prefer", res.getHeaderString(VARY));
            assertNotNull(res.getEntityTag());
            assertFalse(res.getEntityTag().isWeak());
            assertEquals(Set.of(uri(ROOT + "description")), links(res, "describedby"));
            assertEquals(Set.of(LDP.BasicContainer.getURI(), LDP.Container.getURI(), LDP.RDFSource.getURI(),
                        LDP.Resource.getURI()), links(res, "type"));
            assertEquals(Set.of("describedby", "type"),
                    res.getLinks().stream().map(l -> l.getRel()).collect(Collectors.toSet()));
            assertEquals(Set.of(
                        Triple.create(url(ROOT), RDF.type.asNode(), LDP.BasicContainer),
                        Triple.create(url(ROOT), LDP.contains, url(CONTAINER)),
                        Triple.create(url(ROOT), LDP.contains, url(RDF_SOURCE))), triples(res, ROOT));
        }
    }

    @Test
    void testContainer() {
        try (final Response res = request(CONTAINER).get()) {
            assertEquals(200, res.getStatus());
            // The slash is only removed from the triples that the server generates
            assertEquals(Set.of(
                        Triple.create(url(CONTAINER), RDF.type.asNode(), LDP.BasicContainer),
                        Triple.create(url(CONTAINER), LDP.contains, url(BINARY)),
                        Triple.create(url(CONTAINER), DC.title, TITLE),
                        Triple.create(url(CONTAINER), DC.relation, url(CONTAINER + "/"))), triples(res, CONTAINER));
        }
    }

    @Test
    void testContainerDescription() {
        try (final Response res = request(CONTAINER + "/description").get()) {
            assertEquals(200, res.getStatus());
            assertEquals("Accept,Origin", res.getHeaderString(VARY));
            assertEquals(Set.of(uri(CONTAINER)), links(res, "describes"));
            assertTrue(links(res, "describedby").isEmpty());
            assertEquals(Set.of(LDP.RDFSource.getURI(), LDP.Resource.getURI()), links(res, "type"));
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

    @Test
    void testRdfSource() {
        try (final Response res = request(RDF_SOURCE).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(uri(RDF_SOURCE)), links(res, "describedby"));
            assertEquals(Set.of(
                        Triple.create(url(RDF_SOURCE), RDF.type.asNode(), LDP.RDFSource),
                        Triple.create(url(RDF_SOURCE), DC.title, TITLE)), triples(res, RDF_SOURCE));
        }
        try (final Response res = request(RDF_SOURCE + "/description").get()) {
            assertEquals(404, res.getStatus());
        }
    }

    @Test
    void testJsonLd() {
        try (final Response res = request(RDF_SOURCE).header(ACCEPT, "application/ld+json").get()) {
            assertEquals(200, res.getStatus());
            assertEquals("application/ld+json", res.getMediaType().toString());
            assertTrue(res.readEntity(String.class).contains("A title"));
        }
    }

    @Test
    void testPreferCannotReadInternalGraphs() {
        final String prefer = "return=representation; include=\"" + Trellis.PreferAccessControl.getURI() + " "
            + Trellis.PreferAudit.getURI() + " " + EXTENSION_GRAPH.getURI() + "\"";
        try (final Response res = request(RDF_SOURCE).header(PREFER, prefer).get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(
                        Triple.create(url(RDF_SOURCE), RDF.type.asNode(), LDP.RDFSource),
                        Triple.create(url(RDF_SOURCE), DC.title, TITLE)), triples(res, RDF_SOURCE));
        }
    }

    @Test
    void testPreferOmitContainment() {
        final String omit = "; omit=\"" + LDP.PreferContainment.getURI() + "\"";
        try (final Response res = request(CONTAINER).header(PREFER, "return=representation" + omit).get()) {
            assertEquals("return=representation", res.getHeaderString(PREFERENCE_APPLIED));
            assertTrue(triples(res, CONTAINER).stream().noneMatch(t -> t.getPredicate().equals(LDP.contains)));
        }
        try (final Response res = request(CONTAINER).header(PREFER, "return=minimal" + omit).get()) {
            assertEquals(200, res.getStatus());
            assertNull(res.getHeaderString(PREFERENCE_APPLIED));
            assertTrue(triples(res, CONTAINER).stream().anyMatch(t -> t.getPredicate().equals(LDP.contains)));
        }
    }

    @Test
    void testExtensionGraph() {
        try (final Response res = request(RDF_SOURCE + "/ext").get()) {
            assertEquals(200, res.getStatus());
            assertEquals(Set.of(LDP.RDFSource.getURI(), LDP.Resource.getURI()), links(res, "type"));
            assertEquals(Set.of(Triple.create(url(RDF_SOURCE), DC.subject, TITLE)), triples(res, RDF_SOURCE));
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
            assertEquals(Set.of(LDP.NonRDFSource.getURI(), LDP.Resource.getURI()), links(res, "type"));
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
    @ValueSource(strings = {ROOT, CONTAINER, RDF_SOURCE, RDF_SOURCE + "/ext", BINARY, BINARY + "/description"})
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

    @Test
    void testHeadIgnoresRange() {
        try (final Response res = request(BINARY).header(RANGE, "bytes=5-10").head()) {
            assertEquals(200, res.getStatus());
        }
        verify(binaryService, never()).get(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {CONTAINER, BINARY, BINARY + "/description"})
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
        RDF_SOURCE + " | GET,HEAD,OPTIONS,DELETE",
        BINARY + " | GET,HEAD,OPTIONS,DELETE",
        BINARY + "/description | GET,HEAD,OPTIONS",
        RDF_SOURCE + "/ext | GET,HEAD,OPTIONS"})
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
    @ValueSource(strings = {"", "storage", "other", MISSING, MISSING + "/description", CONTAINER + "/", ROOT + "acl",
        ROOT + "linkset", ROOT + "timemap", ROOT + "versions/1496262729", CONTAINER + "/acl",
        CONTAINER + "/pages/0b0a5dc8-1f0c-4b4e-8f56-0a4e5a5b6c02", CONTAINER + "/unknown"})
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

    @Test
    void testCreateRdfSource() {
        final String body = "<> <" + DC.title.getURI() + "> \"A title\" ; a <http://example.com/Type>, <"
            + LDP.BasicContainer.getURI() + "> ; <" + LDP.contains.getURI() + "> <http://example.com/member> .";
        try (final Response res = request(ROOT).header("Slug", "name").post(Entity.entity(body, TURTLE))) {
            assertEquals(201, res.getStatus());
            assertEquals(Set.of(LDP.RDFSource.getURI(), LDP.Resource.getURI()), links(res, "type"));

            final Node id = createdId(res, ROOT);
            final Metadata metadata = verifyCreated("storage");
            assertEquals(id, metadata.getIdentifier());
            assertEquals(LDP.RDFSource, metadata.getInteractionModel());
            assertEquals(Optional.of(Trellis.AnonymousAgent), metadata.getAgent());
            assertTrue(metadata.getBinary().isEmpty());
            // The server manages the LDP types and the containment triples
            assertEquals(Set.of(
                        Quad.create(Trellis.PreferUserManaged, id, DC.title, TITLE),
                        Quad.create(Trellis.PreferUserManaged, id, RDF.type.asNode(),
                            createURI("http://example.com/Type"))), created);
            verifyNotifications(uri(ROOT + getUuid(res)), AS.Create, uri(ROOT));
        }
        verify(binaryService, never()).setContent(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"BasicContainer", "Container"})
    void testCreateContainer(final String type) {
        try (final Response res = request(CONTAINER).header(LINK, type("Resource") + ", " + type(type))
                .post(Entity.entity("<> <" + DC.title.getURI() + "> \"A title\" .", TURTLE))) {
            assertEquals(201, res.getStatus());
            assertTrue(links(res, "type").contains(LDP.BasicContainer.getURI()));
            // The parent is only in the metadata, and never in the URL
            final Node id = createdId(res, ROOT);
            assertEquals(LDP.BasicContainer, verifyCreated(CONTAINER).getInteractionModel());
            assertEquals(Set.of(Quad.create(Trellis.PreferUserManaged, id, DC.title, TITLE)), created);
        }
    }

    @Test
    void testCreateContainerWithoutContent() {
        try (final Response res = request(ROOT).header(LINK, type("BasicContainer")).post(null)) {
            assertEquals(201, res.getStatus());
            assertEquals(LDP.BasicContainer, verifyCreated("storage").getInteractionModel());
            assertTrue(created.isEmpty());
        }
    }

    @Test
    void testCreateBinary() {
        try (final Response res = request(CONTAINER).post(Entity.entity(CONTENT, "text/plain"))) {
            assertEquals(201, res.getStatus());
            assertEquals(Set.of(LDP.NonRDFSource.getURI(), LDP.Resource.getURI()), links(res, "type"));

            final Metadata metadata = verifyCreated(CONTAINER);
            assertEquals(LDP.NonRDFSource, metadata.getInteractionModel());
            final BinaryMetadata content = metadata.getBinary().orElseThrow();
            assertEquals(createURI("file:///new"), content.getIdentifier());
            assertEquals(Optional.of("text/plain"), content.getMimeType());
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
    @ValueSource(strings = {"DirectContainer", "IndirectContainer", "Unknown"})
    void testCreateUnsupportedType(final String type) {
        try (final Response res = request(ROOT).header(LINK, type(type)).post(Entity.entity("", TURTLE))) {
            assertEquals(400, res.getStatus());
            assertEquals(Set.of(Trellis.UnsupportedInteractionModel.getURI()),
                    links(res, LDP.constrainedBy.getURI()));
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\" | application/json | 415",
        "<http://www.w3.org/ns/ldp#RDFSource>; rel=\"type\" | text/plain | 415",
        "<http://www.w3.org/ns/ldp#NonRDFSource>; rel=\"type\" | text/turtle | 415",
        "<http://www.w3.org/ns/ldp#Resource>; rel=\"type\" | text/turtle | 400",
        "invalid | text/turtle | 400"})
    void testCreateInvalid(final String link, final String type, final int status) {
        try (final Response res = request(ROOT).header(LINK, link).post(Entity.entity("Not RDF", type))) {
            assertEquals(status, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testCreateConflictingTypes() {
        try (final Response res = request(ROOT).header(LINK, type("NonRDFSource")).header(LINK, type("RDFSource"))
                .post(Entity.entity("", TURTLE))) {
            assertEquals(400, res.getStatus());
        }
        verifyNothingWritten();
    }

    @Test
    void testCreateConstraintViolation() {
        when(constraintService.constrainedBy(any(), any(), any())).thenAnswer(inv ->
                Stream.of(new ConstraintViolation(Trellis.InvalidProperty,
                        Triple.create(inv.getArgument(0), DC.title, TITLE))));
        try (final Response res = request(ROOT).post(Entity.entity("", TURTLE))) {
            assertEquals(409, res.getStatus());
            assertEquals(Set.of(Trellis.InvalidProperty.getURI()), links(res, LDP.constrainedBy.getURI()));
        }
        verifyNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({RDF_SOURCE + ",405", BINARY + ",405", CONTAINER + "/description,405", MISSING + ",404",
        DELETED + ",410", ROOT + "acl,404"})
    void testCreateNotAllowed(final String path, final int status) {
        try (final Response res = request(path).post(Entity.entity("", TURTLE))) {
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
        final LwsPath path = new LwsAddressing(Map.of()).parse("/" + BINARY).orElseThrow();
        final TrellisRequest request = mock(TrellisRequest.class);
        when(request.getMethod()).thenReturn("DELETE");
        when(request.getHeaders()).thenReturn(new MultivaluedHashMap<>());
        final RequestContext context = new RequestContext(request, bundler, new LwsAddressing(Map.of()), path,
                getBaseUri().toString());
        try (final Response res = new DeleteHandler(context, true).delete()) {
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

    @Test
    void testDeleteStorageConflict() {
        doThrow(new StorageConflictException("Expected")).when(resourceService).delete(any());
        try (final Response res = request(EMPTY).delete()) {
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
    @CsvSource({ROOT + ",405", CONTAINER + "/description,405", RDF_SOURCE + "/ext,405", MISSING + ",404",
        DELETED + ",410", ROOT + "acl,404"})
    void testDeleteNotAllowed(final String path, final int status) {
        try (final Response res = request(path).delete()) {
            assertEquals(status, res.getStatus());
            assertEquals(status == 405, res.getHeaderString(ALLOW) != null);
        }
        verifyNothingWritten();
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
        final Notification second = notifications.getAllValues().get(1);
        assertEquals(Optional.of(createURI(parent)), second.getObject());
        assertTrue(second.getTypes().contains(AS.Update));
    }

    private void verifyNothingWritten() {
        verify(resourceService, never()).create(any(), any());
        verify(resourceService, never()).delete(any());
        verify(resourceService, never()).touch(any());
        verify(binaryService, never()).setContent(any(), any());
        verifyNoInteractions(notificationService);
    }

    private Node createdId(final Response res, final String parent) {
        assertTrue(res.getLocation().toString().matches(uri(parent) + UUID_PATTERN));
        return id(ROOT + getUuid(res));
    }

    private static String getUuid(final Response res) {
        final String location = res.getLocation().toString();
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private static void assertAcceptPost(final Response res) {
        final List<String> types = List.of(res.getHeaderString(ACCEPT_POST).split(","));
        assertTrue(types.containsAll(List.of(TURTLE, "application/ld+json", "*/*")));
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

    private String getStatusLine(final String path) throws IOException {
        final URI base = getBaseUri();
        try (final Socket socket = new Socket(base.getHost(), base.getPort());
                final OutputStream out = socket.getOutputStream(); final InputStream in = socket.getInputStream()) {
            out.write(("GET " + path + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n").getBytes(UTF_8));
            out.flush();
            return new String(in.readAllBytes(), UTF_8).lines().findFirst().orElse("");
        }
    }

    private String uri(final String path) {
        return getBaseUri() + path;
    }

    private Node url(final String path) {
        return createURI(uri(path));
    }

    private Set<Triple> triples(final Response res, final String path) {
        final Graph graph = GraphMemFactory.createDefaultGraph();
        RDFParser.create().source(new ByteArrayInputStream(res.readEntity(String.class).getBytes(UTF_8)))
            .lang(Lang.TURTLE).base(uri(path)).parse(graph);
        try (final Stream<Triple> triples = graph.stream()) {
            return triples.collect(Collectors.toSet());
        }
    }

    private static Set<String> links(final Response res, final String rel) {
        return res.getLinks().stream().filter(link -> link.getRels().contains(rel))
            .map(link -> link.getUri().toString()).collect(Collectors.toSet());
    }

    private static Node id(final String path) {
        return createURI(TRELLIS_DATA_PREFIX + path);
    }
}

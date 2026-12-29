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
package org.trellisldp.jena;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.stream.Stream.of;
import static org.apache.jena.graph.GraphMemFactory.createDefaultGraph;
import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.graph.Triple.create;
import static org.apache.jena.riot.Lang.JSONLD;
import static org.apache.jena.riot.Lang.NTRIPLES;
import static org.apache.jena.riot.Lang.RDFXML;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.apache.jena.vocabulary.DCTerms.spatial;
import static org.apache.jena.vocabulary.DCTerms.subject;
import static org.apache.jena.vocabulary.DCTerms.title;
import static org.apache.jena.vocabulary.DCTypes.Text;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.apache.jena.vocabulary.RDF.uri;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Syntax.LD_PATCH;
import static org.trellisldp.api.Syntax.SPARQL_UPDATE;
import static org.trellisldp.vocabulary.JSONLD.compacted;
import static org.trellisldp.vocabulary.JSONLD.expanded;
import static org.trellisldp.vocabulary.JSONLD.flattened;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.LangBuilder;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.sparql.graph.GraphFactory;
import org.apache.jena.vocabulary.DCTerms;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.IOService;
import org.trellisldp.api.NamespaceService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.Trellis;

/**
 * @author acoburn
 */
@ExtendWith(MockitoExtension.class)
class JenaIOServiceTest {

    private static final String IDENTIFIER = "http://example.com/resource";
    private static final Lang RDFA = LangBuilder.create("RDFa", "text/html").build();

    private final Map<String, String> namespaces = new HashMap<>();

    private JenaIOService service, service3;

    @Mock
    private NamespaceService mockNamespaceService;

    @Mock
    private InputStream mockInputStream;

    @Mock
    private OutputStream mockOutputStream;

    @BeforeEach
    void setUp() {
        namespaces.put("dcterms", DCTerms.NS);
        namespaces.put("rdf", uri);

        service = new JenaIOService();
        service.namespaceService = mockNamespaceService;
        service.relativeIriConfig = Optional.empty();
        service.init();

        service3 = new JenaIOService();
        service3.namespaceService = mockNamespaceService;
        service3.relativeIriConfig = Optional.of(Boolean.TRUE);
        service3.init();
    }

    @Test
    void testJsonLdDefaultSerializer() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service3.write(getTriples(), out, JSONLD, IDENTIFIER);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service3.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check compact serialization", checkCompactSerialization(output, graph));
    }

    @Test
    void testJsonLdExpandedSerializer() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, expanded);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check expanded serialization", checkExpandedSerialization(output, graph));
    }

    @Test
    void testJsonLdExpandedFlatSerializer() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, expanded, flattened);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check expanded serialization", checkExpandedSerialization(output, graph));
    }

    @Test
    void testJsonLdFlatExpandedSerializer() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, flattened, expanded);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check expanded serialization", checkFlattenedSerialization(output, graph));
    }

    @Test
    void testJsonLdCustomSerializerNoopCache() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final IOService svc = JenaIOService.newJenaIOService();

        svc.write(getTriples(), out, JSONLD, IDENTIFIER);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, IDENTIFIER).forEach(graph::add);
        assertTrue(validateGraph(graph), "Not all triples present in output graph!");
    }

    @Test
    void testJsonLdCustomUnrecognizedSerializer() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, createURI("http://www.example.org/context.jsonld"));
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check compact serialization", checkCompactSerialization(output, graph));
    }

    @Test
    void testJsonLdCompactedSerializer() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, compacted);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check compact serialization", checkCompactSerialization(output, graph));
    }

    @Test
    void testJsonLdFlattenedSerializer() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, flattened);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check flattened serialization", checkFlattenedSerialization(output, graph));
    }

    @Test
    void testJsonLdFlattenedSerializer2() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, flattened, compacted);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check flattened serialization", checkFlattenedSerialization(output, graph));
    }

    @Test
    void testJsonLdFlattenedSerializer3() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, flattened, expanded);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check flattened serialization", checkFlattenedSerialization(output, graph));
    }

    @Test
    void testJsonLdFlattenedSerializer4() throws UnsupportedEncodingException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, JSONLD, IDENTIFIER, compacted, flattened);
        final String output = out.toString("UTF-8");
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(output.getBytes(UTF_8)), JSONLD, null).forEach(graph::add);
        assertAll("Check flattened serialization", checkCompactSerialization(output, graph));
    }

    @Test
    void testMalformedInput() {
        final ByteArrayInputStream in = new ByteArrayInputStream("<> <ex:test> a Literal\" . ".getBytes(UTF_8));
        assertThrows(TrellisRuntimeException.class, () ->
                service.read(in, TURTLE, null), "No exception on malformed input!");
    }

    @Test
    void testNTriplesSerializer() {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service3.write(getTriples(), out, NTRIPLES, IDENTIFIER);
        final ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        final org.apache.jena.graph.Graph graph = createDefaultGraph();
        RDFDataMgr.read(graph, in, Lang.NTRIPLES);
        assertTrue(validateGraph(graph), "Failed round-trip for N-Triples!");
    }

    @Test
    void testBufferedSerializer() {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, RDFXML, IDENTIFIER);
        final ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        final org.apache.jena.graph.Graph graph = createDefaultGraph();
        RDFDataMgr.read(graph, in, Lang.RDFXML);
        assertTrue(validateGraph(graph), "Failed round-trip for RDFXML!");
    }

    @Test
    void testTurtleSerializer() {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.write(getTriples(), out, TURTLE, IDENTIFIER);
        final ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        final org.apache.jena.graph.Graph graph = createDefaultGraph();
        RDFDataMgr.read(graph, in, Lang.TURTLE);
        assertTrue(validateGraph(graph), "Failed round-trip for Turtle!");
    }

    @Test
    void testTurtleReaderWithContext() {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);

        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(getClass().getResourceAsStream("/testRdf.ttl"), TURTLE, IDENTIFIER)
            .forEach(graph::add);
        assertTrue(validateGraph(graph), "Failed round-trip for Turtle using a context value!");
    }

    @Test
    void testRdfaNotWritable() {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final Stream<Triple> triples = getComplexTriples();
        assertThrows(TrellisRuntimeException.class, () -> service.write(triples, out, RDFA, "http://example.org/"),
                "No exception thrown with unsupported RDFa syntax!");
    }

    @Test
    void testUpdateError() {
        final Graph graph = GraphFactory.createDefaultGraph();
        getTriples().forEach(graph::add);
        assertEquals(3L, graph.size(), "Incorrect graph size!");
        assertThrows(TrellisRuntimeException.class, () ->
                service.update(graph, "blah blah blah blah blah", SPARQL_UPDATE, null), "no exception on bad update!");
    }

    @Test
    void testReadError() throws IOException {
        doThrow(new IOException()).when(mockInputStream).read(any(byte[].class), anyInt(), anyInt());
        assertThrows(TrellisRuntimeException.class, () -> service.read(mockInputStream, TURTLE, "context"),
                "No read exception on bad input stream!");
    }

    @Test
    void testJsonLdReadError() throws IOException {
        doThrow(new IOException()).when(mockInputStream).readAllBytes();
        assertThrows(TrellisRuntimeException.class, () -> service.read(mockInputStream, JSONLD, "context"),
                "No read exception on bad JSON-LD input stream!");
    }

    @Test
    void testJsonLdReadMalformedJson() {
        final InputStream input = new ByteArrayInputStream("{\"@id\": ".getBytes(UTF_8));
        assertThrows(TrellisRuntimeException.class, () -> service.read(input, JSONLD, IDENTIFIER),
                "No read exception on malformed JSON!");
    }

    @Test
    void testJsonLdReadInvalidIdentifiers() {
        for (final String json : List.of("{\"@id\": \"\", \"@type\": \"some type\"}",
                "{\"@id\": \"not an iri\", \"http://purl.org/dc/terms/title\": \"A title\"}",
                "[{\"@id\": \"\", \"@type\": [\"http://example.com/Type\", \"bad type\"]}]",
                "{\"@id\": \"\", \"http://purl.org/dc/terms/subject\": {\"@id\": \"bad id\"}}")) {
            final InputStream input = new ByteArrayInputStream(json.getBytes(UTF_8));
            assertThrows(TrellisRuntimeException.class, () -> service.read(input, JSONLD, IDENTIFIER),
                    "No read exception on invalid identifier: " + json);
        }
    }

    @Test
    void testJsonLdReadRemoteContext() {
        for (final String location : List.of("http://www.w3.org/ns/anno.jsonld", "https://localhost/context", "context",
                    "file:///etc/hostname")) {
            for (final String context : List.of("\"" + location + "\"", "{\"@import\": \"" + location + "\"}")) {
                final String json = "{\"@context\": " + context + ", \"@id\": \"\"}";
                final InputStream input = new ByteArrayInputStream(json.getBytes(UTF_8));
                final Exception ex = assertThrows(TrellisRuntimeException.class,
                        () -> service.read(input, JSONLD, IDENTIFIER), "No exception for remote context: " + context);
                assertTrue(ex.getMessage().contains("Remote JSON-LD documents are not supported"),
                        "Unexpected error for remote context " + context + ": " + ex.getMessage());
            }
        }
    }

    @Test
    void testJsonLdReadValidIdentifiers() {
        final String json = "{\"@context\": {\"dc\": \"http://purl.org/dc/terms/\","
            + " \"@vocab\": \"http://example.com/\"},"
            + " \"@id\": \"\", \"@type\": [\"dc:Agent\", \"Thing\", \"http://example.com/Type\"],"
            + " \"dc:subject\": {\"@id\": \"_:b0\", \"dc:title\": \"A title\"}, \"dc:relation\": {\"@id\": \"other\"}}";
        final Graph graph = GraphFactory.createDefaultGraph();
        service.read(new ByteArrayInputStream(json.getBytes(UTF_8)), JSONLD, IDENTIFIER).forEach(graph::add);
        assertEquals(6L, graph.size(), "Incorrect graph size!");
        assertTrue(graph.contains(createURI(IDENTIFIER), createURI(uri + "type"),
                    createURI("http://example.com/Thing")), "Missing vocabulary-relative type!");
        assertTrue(graph.contains(createURI(IDENTIFIER), createURI(DCTerms.relation.getURI()),
                    createURI(IDENTIFIER.substring(0, IDENTIFIER.lastIndexOf('/') + 1) + "other")),
                "Missing document-relative identifier!");
    }

    @Test
    void testWriteError() throws IOException {
        when(mockNamespaceService.getNamespaces()).thenReturn(namespaces);
        doThrow(new IOException()).when(mockOutputStream).write(any(byte[].class), anyInt(), anyInt());
        final Stream<Triple> triples = getTriples();
        assertThrows(TrellisRuntimeException.class, () -> service.write(triples, mockOutputStream, TURTLE,
                    IDENTIFIER), "No write exception on bad input stream!");
    }

    @Test
    void testUpdate() {
        final Graph graph = GraphFactory.createDefaultGraph();
        getTriples().forEach(graph::add);
        assertEquals(3L, graph.size(), "Incorrect graph size!");
        service.update(graph, "DELETE WHERE { ?s <http://purl.org/dc/terms/title> ?o }", SPARQL_UPDATE, "test:info");
        assertEquals(2L, graph.size(), "Incorrect graph size, post update!");
        service.update(graph, "INSERT { " +
                "<> <http://purl.org/dc/terms/title> \"Other title\" } WHERE {}", SPARQL_UPDATE,
                "trellis:data/resource");
        assertEquals(3L, graph.size(), "Incorrect graph size, after adding triple!");
        service.update(graph, "DELETE WHERE { ?s ?p ?o };" +
                "INSERT { <> <http://purl.org/dc/terms/title> \"Other title\" } WHERE {}", SPARQL_UPDATE,
                "trellis:data/");
        assertEquals(1L, graph.size(), "Incorrect graph size after removing triples!");
        assertEquals("trellis:data/", graph.stream().findFirst().map(Triple::getSubject)
                .map(Node::getURI).get(), "Incorrect graph subject from updates!");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "LOAD <%s>",
        "LOAD SILENT <%s>",
        "LOAD <%s> INTO GRAPH <http://example.com/graph>",
        "INSERT DATA { <> <http://purl.org/dc/terms/title> \"Title\" } ; LOAD <%s>"})
    void testUpdateLoad(final String update, @TempDir final Path dir) throws IOException {
        final Path file = Files.writeString(dir.resolve("data.nt"),
                "<http://example.com/s> <http://example.com/p> \"A local file\" .");
        final String command = String.format(update, file.toUri());
        final Graph graph = GraphFactory.createDefaultGraph();
        assertThrows(TrellisRuntimeException.class, () -> service.update(graph, command, SPARQL_UPDATE, IDENTIFIER));
        assertTrue(graph.isEmpty(), "The graph changed!");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "INSERT { ?s ?p ?o } WHERE { SERVICE <%s> { ?s ?p ?o } }",
        "INSERT { ?s ?p ?o } WHERE { SERVICE SILENT <%s> { ?s ?p ?o } }",
        "INSERT { <> <http://example.com/p> 1 } WHERE { FILTER NOT EXISTS { SERVICE <%s> { ?s ?p ?o } } }",
        "INSERT { ?s ?p ?o } WHERE { { SELECT * WHERE { SERVICE <%s> { ?s ?p ?o } } } }",
        "LOAD <%s>"})
    void testUpdateSendsNoRequests(final String update) throws IOException {
        final Graph graph = GraphFactory.createDefaultGraph();
        try (final ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            final AtomicInteger connections = new AtomicInteger();
            final Thread thread = new Thread(() -> {
                while (!server.isClosed()) {
                    try (final Socket socket = server.accept()) {
                        connections.incrementAndGet();
                    } catch (final IOException ex) {
                        // The socket was closed
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
            final String command = String.format(update, "http://localhost:" + server.getLocalPort() + "/");
            try {
                service.update(graph, command, SPARQL_UPDATE, IDENTIFIER);
            } catch (final TrellisRuntimeException ex) {
                // SPARQL hides this error in a FILTER or in a SILENT operation
            }
            assertEquals(0, connections.get(), "The server sent a request!");
        }
    }

    @Test
    void testUpdateService() {
        final Graph graph = GraphFactory.createDefaultGraph();
        assertThrows(TrellisRuntimeException.class, () -> service.update(graph,
                    "INSERT { ?s ?p ?o } WHERE { SERVICE <http://localhost:1/> { ?s ?p ?o } }", SPARQL_UPDATE,
                    IDENTIFIER));
        assertTrue(graph.isEmpty(), "The graph changed!");
    }

    @Test
    void testUpdateInvalidSyntax() {
        final Graph graph = GraphFactory.createDefaultGraph();
        getTriples().forEach(graph::add);
        final String patch = "UpdateList <#> <http://example.org/vocab#preferredLanguages> 1..2 ( \"fr\" ) .";
        assertThrows(TrellisRuntimeException.class, () -> service.update(graph, patch, LD_PATCH, null),
                "No exception thrown with invalid update syntax!");
    }

    @Test
    void testWriteInvalidSyntax() {
        final Lang syntax = LangBuilder.create("Fake", "fake/mediatype").build();

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final Stream<Triple> triples = getTriples();
        assertThrows(TrellisRuntimeException.class, () -> service.write(triples, out, syntax,
                    IDENTIFIER), "No exception thrown with invalid write syntax!");
    }

    @Test
    void testReadInvalidSyntax() {
        final Lang syntax = LangBuilder.create("Fake", "fake/mediatype").build();
        final String output = "blah blah blah";

        final InputStream input = new ByteArrayInputStream(output.getBytes(UTF_8));
        assertThrows(TrellisRuntimeException.class, () -> service.read(input, syntax, null),
                "No exception thrown with invalid read syntax!");
    }

    @Test
    void testReadSyntaxes() {
        assertTrue(service.supportedReadSyntaxes().contains(TURTLE), "Turtle not supported for reading!");
        assertTrue(service.supportedReadSyntaxes().contains(JSONLD), "JSON-LD not supported for reading!");
        assertTrue(service.supportedReadSyntaxes().contains(NTRIPLES), "N-Triples not supported for reading!");
        assertFalse(service.supportedReadSyntaxes().contains(RDFA), "RDFa unexpectedly supported for reading!");
        assertFalse(service.supportedReadSyntaxes().contains(RDFXML), "RDF/XML unexpectedly supported for reading!");
    }

    @Test
    void testWriteSyntaxes() {
        assertTrue(service.supportedWriteSyntaxes().contains(TURTLE), "Turtle not supported for writing!");
        assertTrue(service.supportedWriteSyntaxes().contains(JSONLD), "JSON-LD not supported for writing!");
        assertTrue(service.supportedWriteSyntaxes().contains(NTRIPLES), "N-Triples not supported for writing!");
        assertFalse(service.supportedWriteSyntaxes().contains(RDFXML), "RDF/XML unexpectedly supported for writing!");
        assertFalse(service.supportedWriteSyntaxes().contains(RDFA), "RDFa unexpectedly supported for writing!");
    }

    @Test
    void testUpdateSyntaxes() {
        assertTrue(service.supportedUpdateSyntaxes().contains(SPARQL_UPDATE), "SPARQL-Update not supported!");
        assertFalse(service.supportedUpdateSyntaxes().contains(LD_PATCH), "LD-PATCH unexpectedly supported!");
    }

    @Test
    void testShouldUseRelativeIRIs() {
        assertTrue(JenaIOService.shouldUseRelativeIRIs(true));
        assertTrue(JenaIOService.shouldUseRelativeIRIs(false, Trellis.SerializationRelative));
        assertTrue(JenaIOService.shouldUseRelativeIRIs(false, Trellis.SerializationRelative,
                    Trellis.SerializationAbsolute));
        assertTrue(JenaIOService.shouldUseRelativeIRIs(true, Trellis.PreferUserManaged));

        assertFalse(JenaIOService.shouldUseRelativeIRIs(false));
        assertFalse(JenaIOService.shouldUseRelativeIRIs(true, Trellis.SerializationAbsolute));
        assertFalse(JenaIOService.shouldUseRelativeIRIs(true, Trellis.SerializationAbsolute,
                    Trellis.SerializationRelative));
        assertFalse(JenaIOService.shouldUseRelativeIRIs(false, Trellis.PreferServerManaged));
    }

    @Test
    void testShouldSkipNamespace() {
        final String foo = "http://example.com/foo";
        final String ns = "http://example.com/namespace#";
        final Set<String> namespaces = Set.of(ns);
        assertFalse(JenaIOService.shouldAddNamespace(namespaces, ns, null),
                "Added namespace that already exists");
        assertFalse(JenaIOService.shouldAddNamespace(namespaces, foo, null),
                "Added namespace with null base definition");
        assertFalse(JenaIOService.shouldAddNamespace(namespaces, foo, "http://example.com/bar"),
                "Added namespace with matching scheme/host/port");
        assertFalse(JenaIOService.shouldAddNamespace(namespaces, "not a url", "also not a url"),
                "Added invalid namespace");
        assertTrue(JenaIOService.shouldAddNamespace(namespaces, foo, "http://example.com:80/bar"),
                "Missed namespace with different port definition!");
        assertTrue(JenaIOService.shouldAddNamespace(namespaces, foo, "https://example.com/bar"),
                "Missed namespace with different scheme!");
        assertTrue(JenaIOService.shouldAddNamespace(namespaces, foo, "http://example.com:8080/bar"),
                "Missed namespace with different port definition!");
        assertTrue(JenaIOService.shouldAddNamespace(namespaces, "http://test.example/foo", "http://example.com/bar"),
                "Missed namespace with different host!");
    }

    static Stream<Triple> getTriples() {
        final Node sub = createURI(IDENTIFIER);
        return of(
                create(sub, title.asNode(), createLiteralString("A title")),
                create(sub, spatial.asNode(), createURI("http://sws.geonames.org/4929022/")),
                create(sub, type, Text.asNode()));
    }

    static Stream<Triple> getComplexTriples() {
        final Node sub = createURI(IDENTIFIER);
        final Node bn = createBlankNode();
        return of(
                create(sub, title.asNode(), createLiteralString("A title")),
                create(sub, subject.asNode(), bn),
                create(bn, title.asNode(), createLiteralString("Other title")),
                create(sub, spatial.asNode(), createURI("http://sws.geonames.org/4929022/")),
                create(sub, type, Text.asNode()));

    }

    static boolean validateGraph(final Graph graph) {
        return getTriples().map(graph::contains).reduce(true, (acc, x) -> acc && x);
    }

    static Stream<Executable> checkExpandedSerialization(final String serialized, final Graph graph) {
        return of(
                () -> assertTrue(serialized.contains("\"http://purl.org/dc/terms/title\":[{\"@value\":\"A title\"}]"),
                    "no expanded dc:title property!"),
                () -> assertFalse(serialized.contains("\"@context\":"), "unexpected @context!"),
                () -> assertFalse(serialized.contains("\"@graph\":"), "unexpected @graph!"),
                () -> assertTrue(validateGraph(graph), "Not all triples present in output graph!"));
    }

    static Stream<Executable> checkCompactSerialization(final String serialized, final Graph graph) {
        return of(
                () -> assertTrue(serialized.contains("\"dcterms:title\":\"A title\""),
                    "missing/invalid dc:title value!"),
                () -> assertTrue(serialized.contains("\"@context\":"), "missing @context!"),
                () -> assertFalse(serialized.contains("\"@graph\":"), "unexpected @graph!"),
                () -> assertTrue(validateGraph(graph), "Not all triples present in output graph!"));
    }

    static Stream<Executable> checkFlattenedSerialization(final String serialized, final Graph graph) {
        return of(
                () -> assertTrue(serialized.contains("\"dcterms:title\":\"A title\""),
                    "missing/invalid dc:title value!"),
                () -> assertTrue(serialized.contains("\"@context\":"), "missing @context!"),
                () -> assertTrue(serialized.contains("\"@graph\":"), "unexpected @graph!"),
                () -> assertTrue(validateGraph(graph), "Not all triples present in output graph!"));
    }
}

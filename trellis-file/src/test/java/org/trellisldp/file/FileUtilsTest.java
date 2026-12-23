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
package org.trellisldp.file;

import static java.time.Instant.now;
import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralLang;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.Quad;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.Resource;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Test the file utilities.
 */
class FileUtilsTest {

    @Test
    void testParseQuad() {
        final Optional<Quad> quad = FileUtils.parseQuad(
                "<trellis:data/resource> <http://purl.org/dc/terms/title> "
                + "\"Some title\" <http://www.trellisldp.org/ns/trellis#PreferUserManaged> .").findFirst();
        assertTrue(quad.isPresent(), "Quad isn't present in parsed string!");
        quad.ifPresent(q -> {
            assertEquals("trellis:data/resource", q.getSubject().getURI(), "Incorrect subject!");
            assertEquals(DC.title, q.getPredicate(), "Incorrect predicate!");
            assertEquals("Some title", q.getObject().getLiteralLexicalForm(), "Incorrect literal object!");
            assertEquals(Trellis.PreferUserManaged, q.getGraph(), "Incorrect graph name!");
        });
    }

    @Test
    void testParseQuadWithComment() {
        final Optional<Quad> quad = FileUtils.parseQuad(
                "<trellis:data/resource> <http://purl.org/dc/terms/description> "
                + "\"A description\" <http://www.trellisldp.org/ns/trellis#PreferUserManaged> . # some comment")
            .findFirst();
        assertTrue(quad.isPresent(), "Quad isn't present in parsed string!");
        quad.ifPresent(q -> {
            assertEquals("trellis:data/resource", q.getSubject().getURI(), "Incorrect subject!");
            assertEquals(DC.description, q.getPredicate(), "Incorrect predicate!");
            assertEquals("A description", q.getObject().getLiteralLexicalForm(), "Incorrect literal object!");
            assertEquals(Trellis.PreferUserManaged, q.getGraph(), "Incorrect graph name!");
        });
    }

    @Test
    void testParseQuadNoGraph() {
        final Optional<Quad> quad = FileUtils.parseQuad(
                "<trellis:data/resource> <http://purl.org/dc/terms/title> "
                + "\"A different title\" .").findFirst();
        assertTrue(quad.isPresent(), "Quad isn't present in parsed Triple string!");
        quad.ifPresent(q -> {
            assertEquals("trellis:data/resource", q.getSubject().getURI(), "Incorrect subject!");
            assertEquals(DC.title, q.getPredicate(), "Incorrect predicate!");
            assertEquals("A different title", q.getObject().getLiteralLexicalForm(), "Incorrect literal object!");
            assertTrue(q.isDefaultGraph(), "Graph name shouldn't have been present!");
        });
    }

    @Test
    void testParseBadQuad() {
        assertFalse(FileUtils.parseQuad("blah blah blah").findFirst().isPresent(), "Invalid quad shouldn't parse!");
    }

    @Test
    void testSerializeQuad() {
        final Quad quad = Quad.create(Trellis.PreferServerManaged, createURI("trellis:data/resource"),
                DC.subject, createURI("http://example.org"));
        assertEquals("<trellis:data/resource> <http://purl.org/dc/terms/subject> <http://example.org> "
                + "<http://www.trellisldp.org/ns/trellis#PreferServerManaged> .", FileUtils.serializeQuad(quad),
                "Quad isn't serialized properly!");
    }

    @Test
    void testSerializeQuadDefaultGraph() {
        final Quad quad = Quad.create(Quad.defaultGraphIRI, createURI("trellis:data/resource"),
                DC.subject, createURI("http://example.org"));
        assertEquals("<trellis:data/resource> <http://purl.org/dc/terms/subject> <http://example.org> .",
                FileUtils.serializeQuad(quad),
                "Triple isn't serialized properly!");
    }

    @Test
    void testSerializeQuadTerms() {
        final String prefix = "<trellis:data/resource> <http://purl.org/dc/terms/title> ";
        final String graph = " <http://www.trellisldp.org/ns/trellis#PreferUserManaged> .";
        final Node subject = createURI("trellis:data/resource");
        final Map<Node, String> terms = Map.of(
                createLiteralString("A \"quoted\"\nvalue\\"), "\"A \\\"quoted\\\"\\nvalue\\\\\"",
                createLiteralLang("A title", "en"), "\"A title\"@en",
                createLiteralDT("5", XSDDatatype.XSDinteger), "\"5\"^^<http://www.w3.org/2001/XMLSchema#integer>",
                createURI("ex:object"), "<ex:object>");
        terms.forEach((term, expected) -> {
            final Quad quad = Quad.create(Trellis.PreferUserManaged, subject, DC.title, term);
            assertEquals(prefix + expected + graph, FileUtils.serializeQuad(quad), "Incorrect N-Quads value!");
            assertEquals(Optional.of(quad), FileUtils.parseQuad(FileUtils.serializeQuad(quad)).findFirst(),
                    "Quad changed after being written and read!");
        });

        final String bnode = FileUtils.serializeQuad(Quad.create(Trellis.PreferUserManaged, createBlankNode("b0"),
                    DC.title, createBlankNode("b1")));
        assertTrue(bnode.matches("_:\\w+ <http://purl.org/dc/terms/title> _:\\w+" + graph),
                "Bad blank nodes: " + bnode);
    }

    @Test
    void testListFilesBadDirectory() {
        final File file = new File(getClass().getResource("/resource.nq").getFile());
        final File dir = new File(file.getParentFile(), "nonexistent");
        final Path path = dir.toPath();
        assertThrows(UncheckedIOException.class, () -> FileUtils.uncheckedList(path));
    }

    @Test
    void testBadBoundedStream() {
        final InputStream badInput = mock(InputStream.class, inv -> {
                throw new IOException("Expected exception");
            });
        assertThrows(IOException.class, () -> FileUtils.getBoundedStream(badInput, 4, 10));
    }

    @Test
    void testDeleteException() {
        final Path badPath = mock(Path.class, inv -> {
                throw new IOException("Expected exception");
            });
        assertThrows(UncheckedIOException.class, () -> FileUtils.uncheckedDeleteIfExists(badPath));
    }

    @Test
    void testWriteMementoBadDirectory() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        final File file = new File(getClass().getResource("/resource.nq").getFile());
        final Resource res = new FileResource(identifier, file, true);
        final File dir = new File(file.getParentFile(), "nonexistent");
        final Instant time = now();

        assertThrows(UncheckedIOException.class, () -> FileUtils.writeMemento(dir, res, time));
    }

    @Test
    void testFilterServerManaged() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        assertFalse(FileUtils.filterServerManagedQuads(Quad.create(Trellis.PreferServerManaged,
                        identifier, type, LDP.Container), false));
    }
}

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
package org.trellisldp.test;

import static jakarta.ws.rs.core.Response.Status.Family.SUCCESSFUL;
import static java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME;
import static java.util.function.Predicate.isEqual;
import static org.apache.jena.graph.NodeFactory.createLiteralLang;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.junit.jupiter.api.Assertions.*;
import static org.trellisldp.http.HttpConstants.MEMENTO_DATETIME;
import static org.trellisldp.test.TestUtils.getLinks;
import static org.trellisldp.test.TestUtils.readEntityAsGraph;

import jakarta.ws.rs.core.Response;

import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.vocabulary.SKOS;
import org.junit.jupiter.api.function.Executable;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;

/**
 * Run Memento-related tests on a Trellis application.
 */
public interface MementoResourceTests extends MementoCommonTests {

    /**
     * Run the tests.
     * @return the tests
     */
    default Stream<Executable> runTests() {
        setUp();
        return Stream.of(this::testMementosWereFound,
                this::testMementoDateTimeHeader,
                this::testMementoAllowedMethods,
                this::testMementoLdpResource,
                this::testMementoContent);
    }

    /**
     * Build a list of all Mementos.
     * @return the resource mementos
     */
    default Map<String, String> getMementos() {
        final Map<String, String> mementos = new HashMap<>();
        try (final Response res = target(getResourceLocation()).request().get()) {
            getLinks(res).stream().filter(link -> link.getRels().contains("memento"))
                .filter(l -> l.getParams().containsKey("datetime"))
                .forEach(link -> mementos.put(link.getUri().toString(), link.getParams().get("datetime")));
        }
        return mementos;
    }

    /**
     * Test the presence of two memento links.
     */
    default void testMementosWereFound() {
        final Map<String, String> mementos = getMementos();
        assertFalse(mementos.isEmpty(), "Check that mementos were found");
        assertEquals(2, mementos.size(), "Check that 2 mementos were found");
    }

    /**
     * Test the presence of a datetime header for each memento.
     */
    default void testMementoDateTimeHeader() {
        getMementos().forEach((memento, date) -> {
            try (final Response res = target(memento).request().get()) {
                assertEquals(SUCCESSFUL, res.getStatusInfo().getFamily(), "Check for a successful memento request");
                final ZonedDateTime zdt = ZonedDateTime.parse(date, RFC_1123_DATE_TIME);
                assertEquals(zdt, ZonedDateTime.parse(res.getHeaderString(MEMENTO_DATETIME), RFC_1123_DATE_TIME),
                        "Check that the memento-datetime header is correct");
            }
        });
    }

    /**
     * Test allowed methods on memento resources.
     */
    default void testMementoAllowedMethods() {
        getMementos().forEach((memento, date) -> {
            try (final Response res = target(memento).request().get()) {
                assertAll("Check allowed methods", checkMementoAllowedMethods(res));
            }
        });
    }

    /**
     * Test that memento resources are also LDP resources.
     */
    default void testMementoLdpResource() {
        getMementos().forEach((memento, date) -> {
            try (final Response res = target(memento).request().get()) {
                assertAll("Check LDP headers", checkMementoLdpHeaders(res, LDP.RDFSource));
            }
        });
    }

    /**
     * Test the content of memento resources.
     */
    default void testMementoContent() {
        final Map<Node, Graph> graphs = new HashMap<>();
        final Map<String, String> mementos = getMementos();
        mementos.forEach((memento, date) -> {
            try (final Response res = target(memento).request().get()) {
                assertEquals(SUCCESSFUL, res.getStatusInfo().getFamily(), "Check for a successful request");
                graphs.put(createURI(memento), readEntityAsGraph(res.getEntity(), getBaseURL(), TURTLE));
            }
        });

        final Node subject = createURI(getResourceLocation());
        final List<Node> urls = mementos.keySet().stream().sorted().map(NodeFactory::createURI).toList();
        assertEquals(2L, urls.size(), "Check that two mementos were found");
        assertTrue(graphs.containsKey(urls.get(0)), "Check that the first graph is present");
        Optional.ofNullable(graphs.get(urls.get(0))).ifPresent(g -> {
            assertTrue(g.contains(subject, type, SKOS.Concept.asNode()), "Check for a skos:Concept type");
            assertTrue(g.contains(subject, SKOS.prefLabel.asNode(), createLiteralLang("Resource Name", "eng")),
                    "Check for a skos:prefLabel property");
            assertTrue(g.contains(subject, DC.subject, createURI("http://example.org/subject/1")),
                    "Check for a dc:subject property");
            assertEquals(2L, g.stream().map(Triple::getPredicate).filter(isEqual(type).negate()).count(),
                    "Check for two non-type triples");
        });

        assertTrue(graphs.containsKey(urls.get(1)), "Check that the last graph is present");
        Optional.ofNullable(graphs.get(urls.get(1))).ifPresent(g -> {
            assertTrue(g.contains(subject, type, SKOS.Concept.asNode()), "Check for a skos:Concept type");
            assertTrue(g.contains(subject, SKOS.prefLabel.asNode(), createLiteralLang("Resource Name", "eng")),
                    "Check for a skos:prefLabel property");
            assertTrue(g.contains(subject, DC.subject, createURI("http://example.org/subject/1")),
                    "Check for a dc:subject property");
            assertTrue(g.contains(subject, DC.title, createLiteralString("Title")),
                    "Check for a dc:title property");
            assertTrue(g.contains(subject, DC.alternative, createLiteralString("Alternative Title")),
                    "Check for a dc:alternative property");
            assertEquals(4L, g.stream().map(Triple::getPredicate).filter(isEqual(type).negate()).count(),
                    "Check for four non-type triples");
        });
    }
}

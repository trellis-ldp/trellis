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

import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE;
import static jakarta.ws.rs.core.MediaType.TEXT_XML_TYPE;
import static java.time.Instant.ofEpochSecond;
import static java.util.Arrays.asList;
import static java.util.Collections.singletonMap;
import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.riot.Lang.JSONLD;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.openMocks;
import static org.trellisldp.api.TrellisUtils.TRELLIS_BNODE_PREFIX;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.http.HttpConstants.PRECONDITION_REQUIRED;
import static org.trellisldp.vocabulary.JSONLD.compacted;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotAcceptableException;
import jakarta.ws.rs.RedirectionException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.graph.GraphFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.trellisldp.api.IOService;
import org.trellisldp.api.ResourceService;
import org.trellisldp.http.Prefer;
import org.trellisldp.jena.JenaIOService;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.Trellis;

/**
 * @author acoburn
 */
class HttpUtilsTest {

    private static final IOService ioService = JenaIOService.newJenaIOService();
    private static final Node identifier = createURI("trellis:data/resource");

    @Mock
    private ResourceService mockResourceService;

    @Mock
    private DatasetGraph mockDataset;

    @BeforeEach
    void setUp() {
        openMocks(this);
    }

    @Test
    void testGetSyntax() {
        final List<MediaType> types = List.of(APPLICATION_JSON_TYPE, TEXT_XML_TYPE,
                new MediaType("text", "turtle"));

        assertEquals(TURTLE, HttpUtils.getSyntax(ioService, types, null), "Cannot determine Turtle syntax!");
    }

    @Test
    void testGetSyntaxEmpty() {
        assertNull(HttpUtils.getSyntax(ioService, List.of(), "some/type"), "Syntax not rejected!");
        assertEquals(TURTLE, HttpUtils.getSyntax(ioService, List.of(), null), "Turtle not default syntax!");
    }

    @Test
    void testGetBinarySynax() {
        assertNull(HttpUtils.getSyntax(ioService, List.of(MediaType.TEXT_HTML_TYPE, MediaType.WILDCARD_TYPE),
                    "image/png"), "Incorrect binary syntax");
    }

    @Test
    void testGetSyntaxFallback() {
        final List<MediaType> types = List.of(APPLICATION_JSON_TYPE, TEXT_XML_TYPE,
                new MediaType("text", "turtle"));

        assertNull(HttpUtils.getSyntax(ioService, types, "application/json"),
                "Non-RDF syntax is incorrectly handled!");
    }

    @Test
    void testCheckIfModifiedSince() {
        final String time = "Wed, 21 Oct 2015 07:28:00 GMT";
        final Instant timestamp1 = ofEpochSecond(1445412479);
        assertThrows(RedirectionException.class, () -> HttpUtils.checkIfModifiedSince("GET", time, timestamp1));
        final Instant timestamp2 = ofEpochSecond(1445412480);
        assertDoesNotThrow(() -> HttpUtils.checkIfModifiedSince("GET", time, timestamp2));
    }

    @Test
    void testDateConditionsWithoutModified() {
        final String time = "Wed, 21 Oct 2015 07:28:00 GMT";
        final EntityTag etag = new EntityTag("abc");
        assertDoesNotThrow(() -> HttpUtils.checkIfModifiedSince("GET", time, null));
        assertDoesNotThrow(() -> HttpUtils.checkIfUnmodifiedSince(time, null));
        assertFalse(HttpUtils.checkIfRange(time, etag, null), "Date-based If-Range matched a missing date!");
        assertTrue(HttpUtils.checkIfRange("\"abc\"", etag, null), "Strong If-Range etag should still match!");
    }

    @Test
    void testDefaultProfile() {
        final String defaultProfile = "http://example.com/profile";
        final Node profile = HttpUtils.getDefaultProfile(defaultProfile);
        assertEquals(createURI(defaultProfile), profile);
    }

    @Test
    void testGetSyntaxError() {
        final List<MediaType> types = List.of(APPLICATION_JSON_TYPE, TEXT_XML_TYPE);

        assertThrows(NotAcceptableException.class, () -> HttpUtils.getSyntax(ioService, types, null),
                "Not-Acceptable Exception should be thrown when nothing matches");
    }

    @Test
    void testFilterPrefer1() {
        final Set<Node> filtered = HttpUtils.triplePreferences(
                    Prefer.valueOf("return=representation; include=\"" +
                        Trellis.PreferServerManaged.getURI() + "\""));

        assertTrue(filtered.contains(Trellis.PreferServerManaged), "Prefer filter misses server managed quad!");
        assertTrue(filtered.contains(Trellis.PreferUserManaged), "Prefer filter misses user managed quad!");
        assertEquals(4, filtered.size(), "Incorrect size of filtered quad list");
    }

    @Test
    void testFilterPrefer2() {
        final Set<Node> filtered2 = HttpUtils.triplePreferences(Prefer.valueOf("return=representation"));

        assertTrue(filtered2.contains(Trellis.PreferUserManaged), "Prefer filter omits user managed quad!");
        assertEquals(4, filtered2.size(), "Incorrect size of filtered quad list!");
    }

    @Test
    void testFilterPrefer3() {
        final Set<Node> filtered3 = HttpUtils.triplePreferences(Prefer.valueOf("return=representation; include=\"" +
                        Trellis.PreferAudit.getURI() + "\""));

        assertTrue(filtered3.contains(Trellis.PreferAudit), "Prefer filter omits audit quad!");
        assertTrue(filtered3.contains(Trellis.PreferServerManaged),
                "Prefe filter omits server managed quad!");
        assertTrue(filtered3.contains(Trellis.PreferUserManaged), "Prefer filter omits user managed quad!");
        assertEquals(5, filtered3.size(), "Incorrect size of filtered quad list!");
    }

    @Test
    void testFilterPrefer4() {
        final Set<Node> filtered4 = HttpUtils.triplePreferences(Prefer.valueOf("return=representation; include=\"" +
                        Trellis.PreferUserManaged.getURI() + "\""));

        assertFalse(filtered4.contains(Trellis.PreferAudit), "Prefer filter doesn't omit audit quad!");
        assertTrue(filtered4.contains(Trellis.PreferServerManaged), "Prefer filter omits server managed quad!");
        assertTrue(filtered4.contains(Trellis.PreferUserManaged), "Prefer filter omits user managed quad!");
        assertEquals(4, filtered4.size(), "Incorrect size of filtered quad list!");
    }

    @Test
    void testSkolemizeQuadsWithoutNamedGraph() {
        when(mockResourceService.skolemize(any(Node.class))).thenCallRealMethod();
        when(mockResourceService.toInternal(any(Node.class), any())).thenCallRealMethod();

        final Node subject = createURI("http://example.org/resource");
        final var skolemize = HttpUtils.skolemizeQuads(mockResourceService, "http://example.org/");
        for (final Node graph : asList(null, Quad.defaultGraphIRI, Quad.defaultGraphNodeGenerated,
                    Trellis.PreferUserManaged)) {
            assertEquals(Trellis.PreferUserManaged,
                    skolemize.apply(Quad.create(graph, subject, DC.title, createLiteralString("A title"))).getGraph(),
                    "Incorrect graph name for " + graph);
        }
    }

    @Test
    void testSkolemize() {
        final String baseUrl = "http://example.org/";
        final Node literal = createLiteralString("A title");
        final Node bnode = createBlankNode("foo");

        when(mockResourceService.skolemize(any(Node.class))).thenCallRealMethod();
        when(mockResourceService.unskolemize(any(Node.class))).thenCallRealMethod();
        when(mockResourceService.toExternal(any(Node.class), eq(baseUrl))).thenAnswer(inv -> {
            final Node term = inv.getArgument(0);
            if (term.isURI()) {
                final String identifierString = term.getURI();
                if (identifierString.startsWith(TRELLIS_DATA_PREFIX)) {
                    return createURI(baseUrl + identifierString.substring(TRELLIS_DATA_PREFIX.length()));
                }
            }
            return term;
        });
        when(mockResourceService.toInternal(any(Node.class), eq(baseUrl))).thenAnswer(inv -> {
            final Node term = inv.getArgument(0);
            if (term.isURI()) {
                final String identifierString = term.getURI();
                if (identifierString.startsWith(baseUrl)) {
                    return createURI(TRELLIS_DATA_PREFIX + identifierString.substring(baseUrl.length()));
                }
            }
            return term;
        });

        final Node subject = createURI("http://example.org/resource");
        final Graph graph = GraphFactory.createDefaultGraph();
        graph.add(Triple.create(subject, DC.title, literal));
        graph.add(Triple.create(subject, DC.subject, bnode));
        graph.add(Triple.create(bnode, DC.title, literal));

        final List<Triple> triples = graph.stream()
            .map(HttpUtils.skolemizeTriples(mockResourceService, "http://example.org/"))
            .toList();

        assertTrue(triples.stream().anyMatch(t -> t.getSubject().equals(identifier)),
                "subject not in triple stream!");
        assertTrue(triples.stream().anyMatch(t -> t.getObject().equals(literal)), "Literal not in triple stream!");
        assertTrue(triples.stream().anyMatch(t -> t.getSubject().isURI()
                    && t.getSubject().getURI().startsWith(TRELLIS_BNODE_PREFIX)),
                "Skolemized bnode not in triple stream!");

        assertAll(triples.stream().map(HttpUtils.unskolemizeTriples(mockResourceService, "http://example.org/"))
            .map(t -> () -> assertTrue(graph.contains(t), "Graph doesn't include triple: " + t)));
    }

    @Test
    void testMatchIdentifier() {
        final Node root = createURI(TRELLIS_DATA_PREFIX);
        final Node resource = createURI(TRELLIS_DATA_PREFIX + "resource");
        final Node resourceSlash = createURI(TRELLIS_DATA_PREFIX + "resource/");
        assertTrue(HttpUtils.matchIdentifier(root, root));
        assertTrue(HttpUtils.matchIdentifier(resourceSlash, resource));
        assertFalse(HttpUtils.matchIdentifier(resource, resourceSlash));
        assertFalse(HttpUtils.matchIdentifier(root, resource));
        assertFalse(HttpUtils.matchIdentifier(createBlankNode(), root));
    }

    @Test
    void testProfile() {
        final List<MediaType> types = List.of(APPLICATION_JSON_TYPE, TEXT_XML_TYPE,
                new MediaType("application", "ld+json", singletonMap("profile", compacted.getURI())));
        assertEquals(compacted, HttpUtils.getProfile(types, JSONLD), "Incorrect json-ld profile!");
    }

    @Test
    void testMultipleProfiles() {
        final List<MediaType> types = List.of(APPLICATION_JSON_TYPE, TEXT_XML_TYPE,
                new MediaType("application", "ld+json", singletonMap("profile", "first second")));
        assertEquals(createURI("first"), HttpUtils.getProfile(types, JSONLD), "Incorrect json-ld profile!");
    }

    @Test
    void testBlankProfile() {
        final List<MediaType> types = List.of(new MediaType("application", "ld+json",
                    singletonMap("profile", " ")));
        assertNull(HttpUtils.getProfile(types, JSONLD), "Unexpected json-ld profile!");
    }

    @Test
    void testInvalidIfNoneMatch() {
        final EntityTag etag = new EntityTag("abc");
        assertThrows(BadRequestException.class, () -> HttpUtils.checkIfNoneMatch("GET", "\"abc", etag));
        assertThrows(BadRequestException.class, () -> HttpUtils.checkIfNoneMatch("PUT", "\"abc", etag));
    }

    @Test
    void testNoProfile() {
        final List<MediaType> types = List.of(APPLICATION_JSON_TYPE, TEXT_XML_TYPE,
                new MediaType("application", "ld+json"));
        assertNull(HttpUtils.getProfile(types, JSONLD), "Unexpected json-ld profile!");
    }

    @Test
    void testRequirePreconditions() {
        assertDoesNotThrow(() -> HttpUtils.checkRequiredPreconditions(true, "*", null));
        assertDoesNotThrow(() -> HttpUtils.checkRequiredPreconditions(true, null, "Mon, 17 Dec 2018 07:28:00 GMT"));
        assertDoesNotThrow(() -> HttpUtils.checkRequiredPreconditions(false, null, null));
        try (final Response res = assertThrows(ClientErrorException.class, () ->
                HttpUtils.checkRequiredPreconditions(true, null, null)).getResponse()) {
            assertEquals(PRECONDITION_REQUIRED, res.getStatus());
        }
    }
}

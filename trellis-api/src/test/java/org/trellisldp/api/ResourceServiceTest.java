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
package org.trellisldp.api;

import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.vocabulary.LDP;

/**
 * @author acoburn
 */
@ExtendWith(MockitoExtension.class)
class ResourceServiceTest {

    private static final Node existing = createURI("trellis:data/existing");

    @Mock
    private ResourceService mockResourceService;

    @Mock
    private static Resource mockResource;

    @Mock
    private RetrievalService<Resource> mockRetrievalService;

    static class MyRetrievalService implements RetrievalService<Resource> {
        @Override
        public Resource get(final Node id) {
            return mockResource;
        }
    }

    @Test
    void testRetrievalService2() {
        final RetrievalService<Resource> svc = new MyRetrievalService();
        assertEquals(mockResource, svc.get(existing),
                "Incorrect resource returned by retrieval service!");
    }

    @Test
    void testRetrievalService() {
        when(mockRetrievalService.get(existing)).thenAnswer(inv -> mockResource);
        assertEquals(mockResource, mockRetrievalService.get(existing),
                "Incorrect resource found by retrieval service!");
    }

    @Test
    void testDefaultCreate() {
        final Node root = createURI("trellis:data/");
        final Metadata metadata = Metadata.builder(existing).container(root).interactionModel(LDP.RDFSource).build();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        doCallRealMethod().when(mockResourceService).create(any(), any());

        assertDoesNotThrow(() -> mockResourceService.create(metadata, dataset));
        verify(mockResourceService).replace(metadata, dataset);
    }

    @Test
    void testDefaultResourceIdentifier() {
        doCallRealMethod().when(mockResourceService).getResourceIdentifier(any(), any());

        final String path = "path/to/resource";
        final String baseUrl = "https://example.com/";
        assertEquals(createURI(TrellisUtils.TRELLIS_DATA_PREFIX + path),
                mockResourceService.getResourceIdentifier(baseUrl, path),
                "Trellis resource identifier is incorrect!");
    }

    @Test
    void testSkolemization() {
        final Node bnode = createBlankNode("testing");
        final Node iri = createURI("trellis:bnode/testing");
        final Node resource = createURI("trellis:data/resource");

        doCallRealMethod().when(mockResourceService).skolemize(any());
        doCallRealMethod().when(mockResourceService).unskolemize(any());

        assertTrue(mockResourceService.skolemize(bnode).isURI(), "Blank node not skolemized into IRI!");
        assertTrue(mockResourceService.skolemize(bnode).getURI().startsWith("trellis:bnode/"),
                "Skolem node has wrong prefix!");
        assertTrue(mockResourceService.unskolemize(iri).isBlank(), "Skolem IRI not unskolemized to bnode!");
        assertEquals(mockResourceService.unskolemize(iri), mockResourceService.unskolemize(iri),
                "Unskolemized bnodes (from the same skolem node) don't match!");
        assertFalse(mockResourceService.unskolemize(createLiteralString("Test")).isBlank(),
                "Unskolemized literal transformed into blank node!");
        assertFalse(mockResourceService.unskolemize(resource).isBlank(),
                "Unskolemized resource IRI transformed into blank node!");
        assertFalse(mockResourceService.skolemize(createLiteralString("Test2")).isURI(),
                "Unskolemized literal transformed into IRI!");
    }

    @Test
    void testInternalExternal() {
        doCallRealMethod().when(mockResourceService).toInternal(any(), any());
        doCallRealMethod().when(mockResourceService).toExternal(any(), any());

        final String baseUrl = "http://example.com/";
        final Node external = createURI(baseUrl + "resource");
        final Node internal = createURI("trellis:data/resource");
        final Node other = createURI("http://example.org/resource");
        assertEquals(internal, mockResourceService.toInternal(external, baseUrl), "Bad external->internal conversion!");
        assertEquals(external, mockResourceService.toExternal(internal, baseUrl), "Bad internal->external conversion!");
        assertEquals(other, mockResourceService.toInternal(other, baseUrl), "Bad conversion of out-of-domain resource");
        assertEquals(other, mockResourceService.toExternal(other, baseUrl), "Bad conversion of out-of-domain resource");

        final Node bnode = createBlankNode();
        assertEquals(bnode, mockResourceService.toInternal(bnode, baseUrl), "Bad conversion of blank node!");
        assertEquals(bnode, mockResourceService.toExternal(bnode, baseUrl), "Bad conversion of blank node!");

        final Node literal = createLiteralString("A literal");
        assertEquals(literal, mockResourceService.toInternal(literal, baseUrl), "Bad conversion of literal!");
        assertEquals(literal, mockResourceService.toExternal(literal, baseUrl), "Bad conversion of literal!");
    }
}

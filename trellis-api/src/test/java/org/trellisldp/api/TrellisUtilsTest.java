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

import static java.util.Optional.of;
import static java.util.stream.Stream.generate;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.toDataset;
import static org.trellisldp.api.TrellisUtils.toGraph;

import java.util.concurrent.ThreadLocalRandom;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.junit.jupiter.api.Test;

/**
 * @author acoburn
 */
class TrellisUtilsTest {

    private static final long SIZE = 10000L;

    @Test
    void testCollectGraph() {
        final Graph graph = generate(() -> Triple.create(getIRI(), getIRI(), getIRI()))
                .parallel().limit(SIZE).collect(toGraph());
        assertTrue(SIZE >= graph.size(), "Generated graph has too many triples!");
    }

    @Test
    void testCollectDataset() {
        final DatasetGraph dataset = generate(() -> Quad.create(getIRI(), getIRI(), getIRI(), getIRI()))
                .parallel().limit(SIZE).collect(toDataset());
        assertTrue(SIZE >= dataset.stream().count(), "Generated dataset has too many triples!");
    }

    @Test
    void testDatasetCollectorFinisher() {
        final DatasetGraph dataset = generate(() -> Quad.create(getIRI(), getIRI(), getIRI(), getIRI()))
                .parallel().limit(SIZE).collect(toDataset());
        final TrellisUtils.DatasetCollector collector = toDataset();
        assertEquals(dataset, collector.finisher().apply(dataset), "Dataset finisher returns the wrong object!");
    }

    @Test
    void testCreateIRI() {
        assertEquals(createURI("http://example.com/resource"), TrellisUtils.createIRI("http://example.com/resource"));
        assertThrows(IllegalArgumentException.class, () -> TrellisUtils.createIRI("http://example.com/a resource"));
        assertThrows(IllegalArgumentException.class, () -> TrellisUtils.createIRI("http://example.com/<resource"));
        assertThrows(IllegalArgumentException.class, () -> TrellisUtils.createIRI("http://example.com/> <ex:p> <ex:o"));
    }

    @Test
    void testNormalizeIdentifier() {
        final Node root = createURI(TRELLIS_DATA_PREFIX);
        final Node resource = createURI(TRELLIS_DATA_PREFIX + "resource");
        final Node resourceSlash = createURI(TRELLIS_DATA_PREFIX + "resource/");
        final Node resourceSlashQuery = createURI(TRELLIS_DATA_PREFIX + "resource/?ext=description");
        final Node child = createURI("trellis:data/resource/child");
        final Node childHash = createURI("trellis:data/resource/child#hash");
        final Node childSlashHash = createURI("trellis:data/resource/child/#hash");
        final Node childSlashQueryHash = createURI("trellis:data/resource/child/?ext=acl#hash");
        assertEquals(root, TrellisUtils.normalizeIdentifier(root));
        assertEquals(resource, TrellisUtils.normalizeIdentifier(resource));
        assertEquals(resource, TrellisUtils.normalizeIdentifier(resourceSlash));
        assertEquals(resource, TrellisUtils.normalizeIdentifier(resourceSlashQuery));
        assertEquals(child, TrellisUtils.normalizeIdentifier(child));
        assertEquals(child, TrellisUtils.normalizeIdentifier(childHash));
        assertEquals(child, TrellisUtils.normalizeIdentifier(childSlashHash));
        assertEquals(child, TrellisUtils.normalizeIdentifier(childSlashQueryHash));
    }

    @Test
    void testBuildTrellisIdentifier() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        assertEquals(identifier, TrellisUtils.buildTrellisIdentifier("/resource"));
        assertEquals(identifier, TrellisUtils.buildTrellisIdentifier("/resource/"));
        assertEquals(identifier, TrellisUtils.buildTrellisIdentifier("resource"));
        assertEquals(identifier, TrellisUtils.buildTrellisIdentifier("resource/"));
    }

    private Node getIRI() {
        return createURI("ex:" + ThreadLocalRandom.current().ints(5, 'a', 'z' + 1)
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append));
    }

    @Test
    void testGetContainer() {
        final Node root = createURI(TRELLIS_DATA_PREFIX);
        final Node resource = createURI(TRELLIS_DATA_PREFIX + "resource");
        final Node child = createURI(TRELLIS_DATA_PREFIX + "resource/child");
        assertEquals(of(root), TrellisUtils.getContainer(resource), "Resource parent isn't the root resource!");
        assertEquals(of(resource), TrellisUtils.getContainer(child), "Child resource doesn't point to parent!");
        assertFalse(TrellisUtils.getContainer(root).isPresent(), "Root resource has a parent!");
    }

}

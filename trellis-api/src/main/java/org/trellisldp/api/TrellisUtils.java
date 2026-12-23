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

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static java.util.stream.Collector.Characteristics.IDENTITY_FINISH;
import static java.util.stream.Collector.Characteristics.UNORDERED;

import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collector;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.graph.GraphFactory;

/**
 * The TrellisUtils class provides a set of convenience methods related to generating and processing RDF objects.
 *
 * @author acoburn
 */
public final class TrellisUtils {

    private static final String SLASH = "/";

    /**
     * The internal trellis scheme.
     */
    public static final String TRELLIS_SCHEME = "trellis:";

    /**
     * The default internal IRI for the root container.
     */
    public static final String TRELLIS_DATA_PREFIX = TRELLIS_SCHEME + "data/";

    /**
     * The default internal blank node prefix.
     */
    public static final String TRELLIS_BNODE_PREFIX = TRELLIS_SCHEME + "bnode/";

    /**
     * The default internal session prefix.
     */
    public static final String TRELLIS_SESSION_PREFIX = TRELLIS_SCHEME + "session/";

    /**
     * The name of the trellis admin role.
     */
    public static final String TRELLIS_ADMIN_ROLE = "trellis_admin_role";

    /**
     * Create an IRI from a string, which may come from a client.
     *
     * <p>
     * Jena accepts any string as an IRI. This method rejects the characters that would end an IRI in N-Triples or
     * SPARQL.
     *
     * @param iri the IRI value
     * @return an IRI node
     * @throws IllegalArgumentException if the value contains a space or an angle bracket
     */
    public static Node createIRI(final String iri) {
        if (iri.indexOf(' ') >= 0 || iri.indexOf('<') >= 0 || iri.indexOf('>') >= 0) {
            throw new IllegalArgumentException("Invalid character in IRI: " + iri);
        }
        return NodeFactory.createURI(iri);
    }

    /**
     * Get the structural-logical container for this resource.
     *
     * @param identifier the resource identifier
     * @return a container, if one exists. Only the root resource would return empty here.
     */
    public static Optional<Node> getContainer(final Node identifier) {
        if (identifier.getURI().equals(TRELLIS_DATA_PREFIX)) {
            return empty();
        }
        final String path = normalizeIdentifier(identifier.getURI().substring(TRELLIS_DATA_PREFIX.length()));
        final int index = Math.max(path.lastIndexOf('/'), 0);
        return of(createIRI(TRELLIS_DATA_PREFIX + path.substring(0, index)));
    }

    /**
     * For any identifier, normalize its form to remove any hashURIs or trailing slashes.
     * @param identifier the identifier
     * @return a normalized identifier
     */
    public static Node normalizeIdentifier(final Node identifier) {
        final String iri = identifier.getURI();
        if (iri.contains("#") || iri.contains("?") || iri.endsWith(SLASH)) {
            return createIRI(normalizeIdentifier(iri));
        }
        return identifier;
    }

    private static String normalizeIdentifier(final String identifier) {
        return removeTrailingSlash(removeQueryParams(removeFragment(identifier)));
    }

    private static String removeFragment(final String iri) {
        return iri.split("#")[0];
    }

    private static String removeQueryParams(final String iri) {
        return iri.split("\\?")[0];
    }

    private static String removeTrailingSlash(final String iri) {
        if (iri.endsWith(SLASH) && !TRELLIS_DATA_PREFIX.equals(iri)) {
            return iri.substring(0, iri.length() - 1);
        }
        return iri;
    }

    /**
     * Build a Trellis identifier from a path string.
     * @param path the resource path
     * @return the trellis identifier
     */
    public static Node buildTrellisIdentifier(final String path) {
        final String normalized = path.endsWith(SLASH) ? path.substring(0, path.length() - 1) : path;
        if (normalized.startsWith(SLASH)) {
            return createIRI(TRELLIS_DATA_PREFIX + normalizePath(normalized.substring(1)));
        }
        return createIRI(TRELLIS_DATA_PREFIX + normalizePath(normalized));
    }

    /**
     * Normalize a path component for a Trellis identifier.
     * @param path the path
     * @return the normalized path
     */
    public static String normalizePath(final String path) {
        return path.replace(" ", "%20");
    }

    /**
     * Collect a stream of Triples into a Graph.
     *
     * @return a graph
     */
    public static Collector<Triple, ?, Graph> toGraph() {
        return Collector.of(GraphFactory::createDefaultGraph, Graph::add, (left, right) -> {
            right.find().forEachRemaining(left::add);
            return left;
        }, UNORDERED);
    }

    /**
     * Collect a stream of Quads into a Dataset.
     *
     * @return a {@link Collector} that accumulates a {@link Stream} of {@link Quad}s into a {@link DatasetGraph}
     */
    public static DatasetCollector toDataset() {
        return new DatasetCollector();
    }

    static class DatasetCollector implements Collector<Quad, DatasetGraph, DatasetGraph> {

        @Override
        public Supplier<DatasetGraph> supplier() {
            return DatasetGraphFactory::create;
        }

        @Override
        public BiConsumer<DatasetGraph, Quad> accumulator() {
            return DatasetGraph::add;
        }

        @Override
        public BinaryOperator<DatasetGraph> combiner() {
            return (left, right) -> {
                right.find().forEachRemaining(left::add);
                return left;
            };
        }

        @Override
        public Function<DatasetGraph, DatasetGraph> finisher() {
            return x -> x;
        }

        @Override
        public Set<Characteristics> characteristics() {
            return Set.of(UNORDERED, IDENTITY_FINISH);
        }
    }

    private TrellisUtils() {
        // prevent instantiation
    }
}

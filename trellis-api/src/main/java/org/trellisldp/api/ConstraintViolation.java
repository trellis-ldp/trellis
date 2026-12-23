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

import static java.util.Collections.singletonList;
import static org.apache.jena.riot.out.NodeFmtLib.strNT;

import java.util.List;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;

/**
 * A constraint violation in an RDF graph.
 *
 * @param constraint the constraint IRI
 * @param triples the triples that violate the constraint
 * @author acoburn
 */
public record ConstraintViolation(Node constraint, List<Triple> triples) {

    /**
     * Create a new constraint violation with a single triple.
     *
     * @param constraint the constraint IRI
     * @param triple the triple
     */
    public ConstraintViolation(final Node constraint, final Triple triple) {
        this(constraint, singletonList(triple));
    }

    @Override
    public String toString() {
        return constraint.getURI() + ": " + triples.stream().map(ConstraintViolation::serialize).toList();
    }

    private static String serialize(final Triple triple) {
        return strNT(triple.getSubject()) + " " + strNT(triple.getPredicate()) + " " + strNT(triple.getObject()) + " .";
    }
}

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
package org.trellisldp.triplestore;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.graph.Triple.create;

import java.util.Optional;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.sparql.core.Var;
import org.trellisldp.vocabulary.Trellis;

/**
 * Utilities for the Triplestore resource service.
 */
final class TriplestoreUtils {

    public static final Var SUBJECT = Var.alloc("subject");
    public static final Var PREDICATE = Var.alloc("predicate");
    public static final Var OBJECT = Var.alloc("object");
    public static final Var TYPE = Var.alloc("type");

    /** The property for the links that clients manage. It is only used in the server-managed graph. */
    public static final Node LINKSET = createURI(Trellis.getNamespace() + "linkset");

    public static Node getSubject(final QuerySolution qs) {
        return qs.get("subject").asNode();
    }

    public static Node getPredicate(final QuerySolution qs) {
        return qs.get("predicate").asNode();
    }

    public static Node getObject(final QuerySolution qs) {
        return qs.get("object").asNode();
    }

    public static Node getType(final QuerySolution qs) {
        return qs.get("type").asNode();
    }

    public static Optional<Triple> nodesToTriple(final RDFNode s, final RDFNode p, final RDFNode o) {
        if (s != null && p != null && o != null) {
            return of(create(s.asNode(), p.asNode(), o.asNode()));
        }
        return empty();
    }

    private TriplestoreUtils() {
        // prevent instantiation
    }
}

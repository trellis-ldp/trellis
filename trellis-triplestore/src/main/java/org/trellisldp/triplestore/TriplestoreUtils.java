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
import static java.util.stream.Collectors.toMap;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.graph.Triple.create;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.sparql.core.Var;
import org.apache.jena.sparql.syntax.syntaxtransform.QueryTransformOps;
import org.apache.jena.sparql.syntax.syntaxtransform.UpdateTransformOps;
import org.apache.jena.update.UpdateFactory;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.Trellis;

/**
 * Utilities for the services that use a triplestore.
 */
final class TriplestoreUtils {

    private static final String UUID_PREFIX = "urn:uuid:";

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

    /**
     * Run an update.
     * @param connection the connection
     * @param update the update, with variables in the place of values
     * @param values the value of each variable
     */
    public static void update(final RDFConnection connection, final String update, final Map<String, Node> values) {
        try {
            connection.update(UpdateTransformOps.transform(UpdateFactory.create(update), toVariables(values)));
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Could not update the triplestore", ex);
        }
    }

    /**
     * Run a query.
     * @param connection the connection
     * @param query the query, with variables in the place of values
     * @param values the value of each variable
     * @param consumer receives each solution
     */
    public static void select(final RDFConnection connection, final String query, final Map<String, Node> values,
            final Consumer<QuerySolution> consumer) {
        try {
            connection.querySelect(QueryTransformOps.replaceVars(QueryFactory.create(query), toVariables(values)),
                    consumer);
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Could not query the triplestore", ex);
        }
    }

    public static String getString(final QuerySolution qs, final String name) {
        return qs.getLiteral(name).getLexicalForm();
    }

    public static Node toIRI(final UUID identifier) {
        return createURI(UUID_PREFIX + identifier);
    }

    public static UUID toUUID(final Node identifier) {
        return UUID.fromString(identifier.getURI().substring(UUID_PREFIX.length()));
    }

    public static Node literal(final Instant date) {
        return createLiteralDT(date.toString(), XSDDatatype.XSDdateTime);
    }

    public static Node literal(final long number) {
        return createLiteralDT(Long.toString(number), XSDDatatype.XSDinteger);
    }

    public static Node literal(final Object value) {
        return createLiteralString(value.toString());
    }

    private static Map<Var, Node> toVariables(final Map<String, Node> values) {
        return values.entrySet().stream().collect(toMap(entry -> Var.alloc(entry.getKey()), Map.Entry::getValue));
    }

    private TriplestoreUtils() {
        // prevent instantiation
    }
}

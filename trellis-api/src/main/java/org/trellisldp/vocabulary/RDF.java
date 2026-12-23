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
package org.trellisldp.vocabulary;

import static org.apache.jena.graph.NodeFactory.createURI;

import org.apache.jena.graph.Node;

/**
 * RDF Terms from the W3C RDF Syntax Vocabulary.
 *
 * @see <a href="https://www.w3.org/TR/rdf-schema/">RDF Schema 1.1</a> and
 * <a href="https://www.w3.org/TR/rdf11-concepts/">RDF 1.1 Concepts and Abstract Syntax</a>
 *
 * @author acoburn
 */
public final class RDF {

    /* Namespace */
    private static final String URI = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";

    /* Classes */
    public static final Node Property = createURI(getNamespace() + "Property");
    public static final Node Statement = createURI(getNamespace() + "Statement");
    public static final Node Bag = createURI(getNamespace() + "Bag");
    public static final Node Seq = createURI(getNamespace() + "Seq");
    public static final Node Alt = createURI(getNamespace() + "Alt");
    public static final Node List = createURI(getNamespace() + "List");
    public static final Node CompoundLiteral = createURI(getNamespace() + "CompoundLiteral");

    /* Datatypes */
    public static final Node XMLLiteral = createURI(getNamespace() + "XMLLiteral");
    public static final Node HTML = createURI(getNamespace() + "HTML");
    public static final Node langString = createURI(getNamespace() + "langString");
    public static final Node JSON = createURI(getNamespace() + "JSON");

    /* List */
    public static final Node nil = createURI(getNamespace() + "nil");

    /* Properties */
    public static final Node type = createURI(getNamespace() + "type");
    public static final Node subject = createURI(getNamespace() + "subject");
    public static final Node predicate = createURI(getNamespace() + "predicate");
    public static final Node object = createURI(getNamespace() + "object");
    public static final Node value = createURI(getNamespace() + "value");
    public static final Node first = createURI(getNamespace() + "first");
    public static final Node rest = createURI(getNamespace() + "rest");
    public static final Node language = createURI(getNamespace() + "language");
    public static final Node direction = createURI(getNamespace() + "direction");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private RDF() {
        // prevent instantiation
    }
}

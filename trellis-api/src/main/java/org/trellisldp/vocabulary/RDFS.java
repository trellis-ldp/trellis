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
 * RDFS Terms from the W3C RDF Schema Vocabulary.
 *
 * @see <a href="https://www.w3.org/TR/rdf-schema/">RDF Schema 1.1</a> and
 * <a href="https://www.w3.org/TR/rdf11-concepts/">RDF 1.1 Concepts and Abstract Syntax</a>
 *
 * @author acoburn
 */
public final class RDFS {

    /* Namespace */
    private static final String URI = "http://www.w3.org/2000/01/rdf-schema#";

    /* Classes */
    public static final Node Resource = createURI(getNamespace() + "Resource");
    public static final Node Class = createURI(getNamespace() + "Class");
    public static final Node Literal = createURI(getNamespace() + "Literal");
    public static final Node Container = createURI(getNamespace() + "Container");
    public static final Node ContainerMembershipProperty = createURI(getNamespace() + "ContainerMembershipProperty");
    public static final Node Datatype = createURI(getNamespace() + "Datatype");

    /* Properties */
    public static final Node subClassOf = createURI(getNamespace() + "subClassOf");
    public static final Node subPropertyOf = createURI(getNamespace() + "subPropertyOf");
    public static final Node comment = createURI(getNamespace() + "comment");
    public static final Node label = createURI(getNamespace() + "label");
    public static final Node domain = createURI(getNamespace() + "domain");
    public static final Node range = createURI(getNamespace() + "range");
    public static final Node seeAlso = createURI(getNamespace() + "seeAlso");
    public static final Node isDefinedBy = createURI(getNamespace() + "isDefinedBy");
    public static final Node member = createURI(getNamespace() + "member");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private RDFS() {
        // prevent instantiation
    }
}

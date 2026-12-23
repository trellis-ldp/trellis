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
 * RDF Terms from the W3C SKOS Vocabulary.
 *
 * @see <a href="https://www.w3.org/2009/08/skos-reference/skos.html">W3C SKOS Vocabulary</a>
 *
 * @author acoburn
 */
public final class SKOS {

    /* Namespace */
    private static final String URI = "http://www.w3.org/2004/02/skos/core#";

    /* Classes */
    public static final Node Concept = createURI(getNamespace() + "Concept");
    public static final Node ConceptScheme = createURI(getNamespace() + "ConceptScheme");
    public static final Node Collection = createURI(getNamespace() + "Collection");
    public static final Node OrderedCollection = createURI(getNamespace() + "OrderedCollection");

    /* Propreties */
    public static final Node inScheme = createURI(getNamespace() + "inScheme");
    public static final Node hasTopConcept = createURI(getNamespace() + "hasTopConcept");
    public static final Node topConceptOf = createURI(getNamespace() + "topConceptOf");
    public static final Node prefLabel = createURI(getNamespace() + "prefLabel");
    public static final Node altLabel = createURI(getNamespace() + "altLabel");
    public static final Node hiddenLabel = createURI(getNamespace() + "hiddenLabel");
    public static final Node notation = createURI(getNamespace() + "notation");
    public static final Node note = createURI(getNamespace() + "note");
    public static final Node changeNote = createURI(getNamespace() + "changeNote");
    public static final Node definition = createURI(getNamespace() + "definition");
    public static final Node editorialNote = createURI(getNamespace() + "editorialNote");
    public static final Node example = createURI(getNamespace() + "example");
    public static final Node historyNote = createURI(getNamespace() + "historyNote");
    public static final Node scopeNote = createURI(getNamespace() + "scopeNote");
    public static final Node semanticRelation = createURI(getNamespace() + "semanticRelation");
    public static final Node broader = createURI(getNamespace() + "broader");
    public static final Node narrower = createURI(getNamespace() + "narrower");
    public static final Node related = createURI(getNamespace() + "related");
    public static final Node broaderTransitive = createURI(getNamespace() + "broaderTransitive");
    public static final Node narrowerTransitive = createURI(getNamespace() + "narrowerTransitive");
    public static final Node member = createURI(getNamespace() + "member");
    public static final Node memberList = createURI(getNamespace() + "memberList");
    public static final Node mappingRelation = createURI(getNamespace() + "mappingRelation");
    public static final Node broadMatch = createURI(getNamespace() + "broadMatch");
    public static final Node narrowMatch = createURI(getNamespace() + "narrowMatch");
    public static final Node relatedMatch = createURI(getNamespace() + "relatedMatch");
    public static final Node exactMatch = createURI(getNamespace() + "exactMatch");
    public static final Node closeMatch = createURI(getNamespace() + "closeMatch");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private SKOS() {
        // prevent instantiation
    }
}

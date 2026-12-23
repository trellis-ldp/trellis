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
 * JSON-LD vocabulary terms.
 *
 * @see <a href="https://www.w3.org/ns/json-ld">The JSON-LD Vocabulary</a>
 *
 * @author acoburn
 */
public final class JSONLD {

    /* Namespace */
    private static final String URI = "http://www.w3.org/ns/json-ld#";

    /* Properties */
    public static final Node context = createURI(getNamespace() + "context");
    public static final Node id = createURI(getNamespace() + "id");
    public static final Node type = createURI(getNamespace() + "type");

    /* Named Individuals */
    public static final Node compacted = createURI(getNamespace() + "compacted");
    public static final Node expanded = createURI(getNamespace() + "expanded");
    public static final Node flattened = createURI(getNamespace() + "flattened");
    public static final Node frame = createURI(getNamespace() + "frame");
    public static final Node framed = createURI(getNamespace() + "framed");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private JSONLD() {
        // prevent instantiation
    }
}

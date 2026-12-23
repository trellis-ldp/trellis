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
 * RDF Terms from the Memento Vocabulary.
 *
 * @see <a href="https://tools.ietf.org/html/rfc7089">HTTP Framework for Time-Based Access to Resource States</a>
 *
 * @author acoburn
 */
public final class Memento {

    /* Namespace */
    private static final String URI = "http://mementoweb.org/ns#";

    /* Classes */
    public static final Node Memento = createURI(getNamespace() + "Memento");
    public static final Node OriginalResource = createURI(getNamespace() + "OriginalResource");
    public static final Node TimeGate = createURI(getNamespace() + "TimeGate");
    public static final Node TimeMap = createURI(getNamespace() + "TimeMap");

    /* Properties */
    public static final Node memento = createURI(getNamespace() + "memento");
    public static final Node mementoDatetime = createURI(getNamespace() + "mementoDatetime");
    public static final Node timegate = createURI(getNamespace() + "timegate");
    public static final Node timemap = createURI(getNamespace() + "timemap");
    public static final Node original = createURI(getNamespace() + "original");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private Memento() {
        // prevent instantiation
    }
}

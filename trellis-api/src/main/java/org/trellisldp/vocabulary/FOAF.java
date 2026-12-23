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
 * RDF Terms from the FOAF Vocabulary.
 *
 * @see <a href="http://xmlns.com/foaf/spec/">Foaf Vocabulary</a>
 *
 * @author acoburn
 */
public final class FOAF {

    /* Namespace */
    private static final String URI = "http://xmlns.com/foaf/0.1/";

    /* Classes */
    public static final Node Agent = createURI(getNamespace() + "Agent");
    public static final Node Document = createURI(getNamespace() + "Document");
    public static final Node Group = createURI(getNamespace() + "Group");
    public static final Node Image = createURI(getNamespace() + "Image");
    public static final Node Organization = createURI(getNamespace() + "Organization");
    public static final Node Person = createURI(getNamespace() + "Person");
    public static final Node Project = createURI(getNamespace() + "Project");

    /* Properties */
    public static final Node age = createURI(getNamespace() + "age");
    public static final Node familyName = createURI(getNamespace() + "familyName");
    public static final Node givenName = createURI(getNamespace() + "givenName");
    public static final Node homepage = createURI(getNamespace() + "homepage");
    public static final Node img = createURI(getNamespace() + "img");
    public static final Node isPrimaryTopicOf = createURI(getNamespace() + "isPrimaryTopicOf");
    public static final Node knows = createURI(getNamespace() + "knows");
    public static final Node made = createURI(getNamespace() + "made");
    public static final Node maker = createURI(getNamespace() + "maker");
    public static final Node member = createURI(getNamespace() + "member");
    public static final Node mbox = createURI(getNamespace() + "mbox");
    public static final Node name = createURI(getNamespace() + "name");
    public static final Node page = createURI(getNamespace() + "page");
    public static final Node primaryTopic = createURI(getNamespace() + "primaryTopic");
    public static final Node title = createURI(getNamespace() + "title");
    public static final Node weblog = createURI(getNamespace() + "weblog");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private FOAF() {
        // prevent instantiation
    }
}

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
 * RDF Terms from the W3C ACL Vocabulary.
 *
 * @see <a href="https://www.w3.org/wiki/WebAccessControl">WebAccessControl Wiki</a>
 *
 * @author acoburn
 */
public final class ACL {

    /* Namespace */
    private static final String URI = "http://www.w3.org/ns/auth/acl#";

    /* Classes */
    public static final Node Access = createURI(getNamespace() + "Access");
    public static final Node Append = createURI(getNamespace() + "Append");
    public static final Node AuthenticatedAgent = createURI(getNamespace() + "AuthenticatedAgent");
    public static final Node Authorization = createURI(getNamespace() + "Authorization");
    public static final Node Control = createURI(getNamespace() + "Control");
    public static final Node Read = createURI(getNamespace() + "Read");
    public static final Node Origin = createURI(getNamespace() + "Origin");
    public static final Node Write = createURI(getNamespace() + "Write");

    /* Properties */
    public static final Node accessControl = createURI(getNamespace() + "accessControl");
    public static final Node accessTo = createURI(getNamespace() + "accessTo");
    public static final Node accessToClass = createURI(getNamespace() + "accessToClass");
    public static final Node agent = createURI(getNamespace() + "agent");
    public static final Node agentClass = createURI(getNamespace() + "agentClass");
    public static final Node agentGroup = createURI(getNamespace() + "agentGroup");
    public static final Node default_ = createURI(getNamespace() + "default");
    public static final Node delegates = createURI(getNamespace() + "delegates");
    public static final Node mode = createURI(getNamespace() + "mode");
    public static final Node origin = createURI(getNamespace() + "origin");
    public static final Node owner = createURI(getNamespace() + "owner");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private ACL() {
        // prevent instantiation
    }
}

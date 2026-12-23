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
 * RDF Terms from the trellis vocabulary.
 *
 * @see <a href="https://www.trellisldp.org/ns/trellis.html">Trellis vocabulary</a>
 *
 * @author acoburn
 */
public final class Trellis {

    /* Namespace */
    private static final String URI = "http://www.trellisldp.org/ns/trellis#";

    /* Classes */
    public static final Node ConstraintViolation = createURI(getNamespace() + "ConstraintViolation");
    public static final Node DeletedResource = createURI(getNamespace() + "DeletedResource");

    /* Properties */
    public static final Node effectiveAcl = createURI(getNamespace() + "effectiveAcl");

    /* Named Individuals */
    public static final Node AdministratorAgent = createURI(getNamespace() + "AdministratorAgent");
    public static final Node AnonymousAgent = createURI(getNamespace() + "AnonymousAgent");
    public static final Node InvalidType = createURI(getNamespace() + "InvalidType");
    public static final Node InvalidRange = createURI(getNamespace() + "InvalidRange");
    public static final Node InvalidCardinality = createURI(getNamespace() + "InvalidCardinality");
    public static final Node InvalidProperty = createURI(getNamespace() + "InvalidProperty");
    public static final Node PreferAccessControl = createURI(getNamespace() + "PreferAccessControl");
    public static final Node PreferAudit = createURI(getNamespace() + "PreferAudit");
    public static final Node PreferServerManaged = createURI(getNamespace() + "PreferServerManaged");
    public static final Node PreferUserManaged = createURI(getNamespace() + "PreferUserManaged");
    public static final Node SerializationAbsolute = createURI(getNamespace() + "SerializationAbsolute");
    public static final Node SerializationRelative = createURI(getNamespace() + "SerializationRelative");
    public static final Node UnsupportedInteractionModel = createURI(getNamespace() + "UnsupportedInteractionModel");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private Trellis() {
        // prevent instantiation
    }
}

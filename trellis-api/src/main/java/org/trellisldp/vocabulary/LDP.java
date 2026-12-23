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

import static java.util.Collections.unmodifiableMap;
import static org.apache.jena.graph.NodeFactory.createURI;

import java.util.HashMap;
import java.util.Map;

import org.apache.jena.graph.Node;

/**
 * RDF Terms from the LDP Vocabulary.
 *
 * @see <a href="https://www.w3.org/ns/ldp">LDP Vocabulary</a>
 *
 * @author acoburn
 */
public final class LDP {

    /* Namespace */
    private static final String URI = "http://www.w3.org/ns/ldp#";

    /* Superclass mapping */
    private static final Map<Node, Node> superclassOf;

    /* Classes */
    public static final Node BasicContainer = createURI(getNamespace() + "BasicContainer");
    public static final Node Container = createURI(getNamespace() + "Container");
    public static final Node DirectContainer = createURI(getNamespace() + "DirectContainer");
    public static final Node IndirectContainer = createURI(getNamespace() + "IndirectContainer");
    public static final Node NonRDFSource = createURI(getNamespace() + "NonRDFSource");
    public static final Node Resource = createURI(getNamespace() + "Resource");
    public static final Node RDFSource = createURI(getNamespace() + "RDFSource");

    /* Properties */
    public static final Node contains = createURI(getNamespace() + "contains");
    public static final Node hasMemberRelation = createURI(getNamespace() + "hasMemberRelation");
    public static final Node inbox = createURI(getNamespace() + "inbox");
    public static final Node insertedContentRelation = createURI(getNamespace() + "insertedContentRelation");
    public static final Node isMemberOfRelation = createURI(getNamespace() + "isMemberOfRelation");
    public static final Node member = createURI(getNamespace() + "member");
    public static final Node membershipResource = createURI(getNamespace() + "membershipResource");

    /* Prefer-related Classes */
    public static final Node PreferContainment = createURI(getNamespace() + "PreferContainment");
    public static final Node PreferMembership = createURI(getNamespace() + "PreferMembership");
    public static final Node PreferMinimalContainer = createURI(getNamespace() + "PreferMinimalContainer");

    /* Paging Classes */
    public static final Node PageSortCriterion = createURI(getNamespace() + "PageSortCriterion");
    public static final Node Ascending = createURI(getNamespace() + "Ascending");
    public static final Node Descending = createURI(getNamespace() + "Descending");
    public static final Node Page = createURI(getNamespace() + "Page");

    /* Paging Properties */
    public static final Node constrainedBy = createURI(getNamespace() + "constrainedBy");
    public static final Node pageSortCriteria = createURI(getNamespace() + "pageSortCriteria");
    public static final Node pageSortPredicate = createURI(getNamespace() + "pageSortPredicate");
    public static final Node pageSortOrder = createURI(getNamespace() + "pageSortOrder");
    public static final Node pageSortCollation = createURI(getNamespace() + "pageSortCollation");
    public static final Node pageSequence = createURI(getNamespace() + "pageSequence");

    /* Other Classes */
    public static final Node MemberSubject = createURI(getNamespace() + "MemberSubject");

    static {
        final Map<Node, Node> data = new HashMap<>();
        data.put(NonRDFSource, Resource);
        data.put(RDFSource, Resource);
        data.put(Container, RDFSource);
        data.put(BasicContainer, Container);
        data.put(DirectContainer, Container);
        data.put(IndirectContainer, Container);
        superclassOf = unmodifiableMap(data);
    }

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    /**
     * Get the superclass of this LDP type.
     * @param type the type
     * @return the superclass or null if none exists.
     */
    public static Node getSuperclassOf(final Node type) {
        return superclassOf.get(type);
    }

    private LDP() {
        // prevent instantiation
    }
}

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
package org.trellisldp.webac;

import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.graph.GraphFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.PROV;

/**
 * @author acoburn
 */
class AuthorizationTest {

    private final Graph graph = GraphFactory.createDefaultGraph();

    private final Node subject = createURI("trellis:data/resource");

    @BeforeEach
    void setUp() {

        final Node other = createURI("trellis:data/other");

        graph.clear();

        graph.add(Triple.create(subject, ACL.agent, createURI("info:agent/foo")));
        graph.add(Triple.create(subject, ACL.agent, createURI("info:agent/bar")));
        graph.add(Triple.create(other, ACL.agent, createURI("info:agent/baz")));

        graph.add(Triple.create(subject, ACL.agentClass, createURI("info:agent/SomeClass")));
        graph.add(Triple.create(other, ACL.agentClass, createURI("info:agent/SomeOtherClass")));

        graph.add(Triple.create(subject, ACL.agentGroup, createURI("info:group/group1")));
        graph.add(Triple.create(subject, ACL.agentGroup, createURI("info:group/group2")));
        graph.add(Triple.create(subject, ACL.agentGroup, createURI("info:group/group3")));
        graph.add(Triple.create(subject, ACL.agentGroup, createURI("info:group/group4")));

        graph.add(Triple.create(subject, ACL.mode, ACL.Read));

        graph.add(Triple.create(subject, ACL.accessTo, createURI("trellis:data/resource2")));
        graph.add(Triple.create(subject, ACL.accessTo, createURI("trellis:data/resource3")));
        graph.add(Triple.create(subject, ACL.accessTo, createURI("trellis:data/resource4")));
        graph.add(Triple.create(subject, ACL.accessTo, createURI("trellis:data/resource4")));
        graph.add(Triple.create(other, ACL.accessTo, createURI("trellis:data/resource5")));

        graph.add(Triple.create(subject, ACL.accessToClass, PROV.Activity));
        graph.add(Triple.create(other, ACL.accessToClass, PROV.Entity));

        graph.add(Triple.create(subject, ACL.default_, createURI("trellis:data/container")));
    }

    @Test
    void testGraph() {
        final Authorization auth = Authorization.from(subject, graph);

        assertEquals(subject, auth.getIdentifier(), "Incorrect identifier!");
        assertEquals(2, auth.getAgent().size(), "Incorrect number of agents!");
        assertTrue(auth.getAgent().contains(createURI("info:agent/foo")), "Expected agent missing!");
        assertTrue(auth.getAgent().contains(createURI("info:agent/bar")), "Expected agent missing!");

        assertEquals(1, auth.getAgentClass().size(), "Incorrect number of agentClasses!");
        assertTrue(auth.getAgentClass().contains(createURI("info:agent/SomeClass")), "agentClass value missing!");

        assertEquals(4, auth.getAgentGroup().size(), "Incorrect number of agentGroups!");
        assertTrue(auth.getAgentGroup().contains(createURI("info:group/group1")), "agentGroup value missing!");

        assertEquals(1, auth.getMode().size(), "Incorrect number of modes!");
        assertTrue(auth.getMode().contains(ACL.Read), "Read mode missing!");

        assertEquals(3, auth.getAccessTo().size(), "Incorrect number of accessTo values!");
        assertTrue(auth.getAccessTo().contains(createURI("trellis:data/resource2")), "missing accessTo value!");
        assertTrue(auth.getAccessTo().contains(createURI("trellis:data/resource3")), "missing accessTo value!");
        assertTrue(auth.getAccessTo().contains(createURI("trellis:data/resource4")), "missing accessTo value!");

        assertEquals(1, auth.getDefault().size(), "Incorrect number of default values!");
        assertTrue(auth.getDefault().contains(createURI("trellis:data/container")), "missing default value!");
    }

    @Test
    void testNormalizeIdentifier() {
        final Node iri = createURI("trellis:data/resource");
        final Node iriSlash = createURI("trellis:data/resource/");
        final Node root = createURI("trellis:data/");
        assertEquals(iri, Authorization.normalizeIdentifier(Triple.create(subject, ACL.accessTo, iri)));
        assertEquals(iri, Authorization.normalizeIdentifier(Triple.create(subject, ACL.accessTo, iriSlash)));
        assertEquals(root, Authorization.normalizeIdentifier(Triple.create(subject, ACL.accessTo, root)));
        assertNull(Authorization.normalizeIdentifier(Triple.create(subject, ACL.accessTo, createBlankNode())));
    }
}

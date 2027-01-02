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
package org.trellisldp.triplestore;

import static java.util.UUID.randomUUID;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.query.DatasetFactory.wrap;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.trellisldp.test.AccessServiceTests.ROOT;
import static org.trellisldp.test.AccessServiceTests.newAgent;
import static org.trellisldp.triplestore.TriplestoreTestUtils.asRemote;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.apache.jena.graph.Node;
import org.apache.jena.query.Query;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.update.UpdateRequest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.AccessAction;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.AccessTarget;
import org.trellisldp.api.DefaultIdentifierService;
import org.trellisldp.api.GrantPermission;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.test.AccessServiceTests;

class TriplestoreAccessServiceTest {

    abstract static class Base implements AccessServiceTests {
        private final AccessService svc;
        private final ResourceService resources;

        Base(final RDFConnection connection, final boolean remote) {
            svc = buildService(remote ? asRemote(connection) : connection);
            resources = buildResourceService(connection);
        }

        @Override
        public AccessService getAccessService() {
            return svc;
        }

        @Override
        public ResourceService getResourceService() {
            return resources;
        }
    }

    @Nested
    class InMemory extends Base {
        InMemory() {
            super(RDFConnection.connect(wrap(DatasetGraphFactory.createTxnMem())), false);
        }
    }

    @Nested
    class TDB2 extends Base {
        TDB2() throws URISyntaxException {
            // This is in the build directory, because Windows can't delete the files while TDB2 has them open
            super(TriplestoreResourceService.buildRDFConnection(
                        Path.of(TriplestoreAccessServiceTest.class.getResource("/simplelogger.properties").toURI())
                            .resolveSibling("access-grants").toString()), false);
        }
    }

    @Nested
    class Remote extends Base {
        Remote() {
            super(RDFConnection.connect(wrap(DatasetGraphFactory.createTxnMem())), true);
        }
    }

    @Test
    void testPermissionInResourceGraph() {
        final DatasetGraph dataset = DatasetGraphFactory.createTxnMem();
        final RDFConnection connection = RDFConnection.connect(wrap(dataset));
        buildResourceService(connection);
        final AccessService svc = buildService(connection);
        final Node agent = newAgent();
        final String triples = """
            PREFIX dc: <http://purl.org/dc/terms/>
            PREFIX trellis: <http://www.trellisldp.org/ns/trellis#>
            INSERT DATA { GRAPH <%1$s> {
                <%1$s> trellis:storage <trellis:data/> ; dc:created "2027-01-01T00:00:00Z" .
                <%1$s#p> trellis:assignee <%2$s> ; trellis:actions "READ" ; trellis:constraints "[]" ;
                    trellis:collection <trellis:data/> ; trellis:target <trellis:data/> .
            } }""";
        connection.update(triples.formatted("trellis:data/" + randomUUID(), agent.getURI()));
        assertEquals(List.of(), svc.getPermissions(ROOT, agent), "Check that clients can't store permissions");

        // The same triples count once the graph is listed
        final String graph = "urn:uuid:" + randomUUID();
        connection.update(triples.formatted(graph, agent.getURI()));
        dataset.executeWrite(() -> dataset.add(createURI("http://www.trellisldp.org/ns/trellis#AccessGrants"),
                    createURI(graph), createURI("http://www.trellisldp.org/ns/trellis#storage"), ROOT));
        assertEquals(1, svc.getPermissions(ROOT, agent).size(), "Check that the triples are valid");
    }

    @Test
    void testDeletedRequestContent() {
        final DatasetGraph dataset = DatasetGraphFactory.createTxnMem();
        final RDFConnection connection = RDFConnection.connect(wrap(dataset));
        buildResourceService(connection);
        final AccessService svc = buildService(connection);
        final UUID identifier = randomUUID();
        final Node graph = createURI("urn:uuid:" + identifier);
        svc.createRequest(new AccessDocument(identifier, ROOT, "{}", Instant.parse("2027-01-01T00:00:00Z")),
                List.of(new GrantPermission(newAgent(), Set.of(new AccessTarget(ROOT, true)),
                        new AccessPermission(Set.of(AccessAction.READ), List.of()))));
        assertTrue(dataset.calculateRead(() -> dataset.containsGraph(graph)), "Check the stored content");
        svc.deleteRequest(ROOT, identifier);
        assertFalse(dataset.calculateRead(() -> dataset.containsGraph(graph)), "Check that no content is left");
    }

    @Test
    void testConnectionErrors() {
        final RDFConnection connection = mock(RDFConnection.class);
        doThrow(new IllegalStateException("Expected")).when(connection).update(any(UpdateRequest.class));
        doThrow(new IllegalStateException("Expected")).when(connection).querySelect(any(Query.class), any());
        final AccessService svc = buildService(connection);
        final UUID identifier = randomUUID();
        assertThrows(TrellisRuntimeException.class, () -> svc.revokeGrant(ROOT, identifier));
        assertThrows(TrellisRuntimeException.class, () -> svc.getGrant(ROOT, identifier, null));
    }

    private static AccessService buildService(final RDFConnection connection) {
        final TriplestoreAccessService service = new TriplestoreAccessService();
        service.rdfConnection = connection;
        return service;
    }

    private static ResourceService buildResourceService(final RDFConnection connection) {
        final TriplestoreResourceService service = new TriplestoreResourceService();
        service.rdfConnection = connection;
        service.idService = new DefaultIdentifierService();
        service.initialize();
        return service;
    }
}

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

import static org.apache.jena.query.DatasetFactory.wrap;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Consumer;

import org.apache.jena.query.Query;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.update.UpdateFactory;
import org.apache.jena.update.UpdateRequest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.test.DeletionJobServiceTests;

class TriplestoreDeletionJobServiceTest {

    @Nested
    class InMemory implements DeletionJobServiceTests {
        private final DeletionJobService svc = buildService(
                RDFConnection.connect(wrap(DatasetGraphFactory.createTxnMem())));

        @Override
        public DeletionJobService getDeletionJobService() {
            return svc;
        }
    }

    @Nested
    class TDB2 implements DeletionJobServiceTests {
        private final DeletionJobService svc;

        TDB2() throws URISyntaxException {
            // This is in the build directory, because Windows can't delete the files while TDB2 has them open
            final Path resource = Path.of(getClass().getResource("/simplelogger.properties").toURI());
            svc = buildService(TriplestoreResourceService.buildRDFConnection(
                        resource.resolveSibling("deletion-jobs").toString()));
        }

        @Override
        public DeletionJobService getDeletionJobService() {
            return svc;
        }
    }

    /** A remote triplestore receives each request as text. */
    @Nested
    class Remote implements DeletionJobServiceTests {
        private final DeletionJobService svc = buildService(
                asRemote(RDFConnection.connect(wrap(DatasetGraphFactory.createTxnMem()))));

        @Override
        public DeletionJobService getDeletionJobService() {
            return svc;
        }
    }

    @Test
    void testConnectionErrors() {
        final RDFConnection connection = mock(RDFConnection.class);
        doThrow(new IllegalStateException("Expected")).when(connection).update(any(UpdateRequest.class));
        doThrow(new IllegalStateException("Expected")).when(connection).querySelect(any(Query.class), any());
        final DeletionJobService svc = buildService(connection);
        final UUID identifier = UUID.randomUUID();
        assertThrows(TrellisRuntimeException.class, () -> svc.claim(DeletionJobServiceTests.TIMEOUT));
        assertThrows(TrellisRuntimeException.class, () -> svc.get(identifier));
    }

    private static DeletionJobService buildService(final RDFConnection connection) {
        final TriplestoreDeletionJobService service = new TriplestoreDeletionJobService();
        service.rdfConnection = connection;
        return service;
    }

    private static RDFConnection asRemote(final RDFConnection local) {
        final RDFConnection connection = mock(RDFConnection.class);
        doAnswer(inv -> {
            local.update(UpdateFactory.create(inv.getArgument(0, UpdateRequest.class).toString()));
            return null;
        }).when(connection).update(any(UpdateRequest.class));
        doAnswer(inv -> {
            final Consumer<QuerySolution> consumer = inv.getArgument(1);
            local.querySelect(QueryFactory.create(inv.getArgument(0, Query.class).toString()), consumer);
            return null;
        }).when(connection).querySelect(any(Query.class), any());
        return connection;
    }
}

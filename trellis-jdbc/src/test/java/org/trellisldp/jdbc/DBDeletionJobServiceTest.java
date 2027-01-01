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
package org.trellisldp.jdbc;

import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import java.sql.Connection;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.test.DeletionJobServiceTests;

@DisabledOnOs(WINDOWS)
class DBDeletionJobServiceTest implements DeletionJobServiceTests {

    private final DBDeletionJobService svc = buildService();

    @Override
    public DeletionJobService getDeletionJobService() {
        return svc;
    }

    @Test
    void testClaimSkipsLockedJobs() throws Exception {
        final DeletionJob first = svc.create(TARGET, AGENT, null, null, BASE_URL);
        final DeletionJob second = svc.create(createURI(TARGET.getURI() + "/child"), AGENT, null, null, BASE_URL);
        try (final Connection conn = svc.ds.getConnection()) {
            conn.setAutoCommit(false);
            DBQueries.query(conn, "SELECT id FROM deletion_job WHERE id = ? FOR UPDATE", rs -> rs.getString(1),
                    first.identifier());
            assertEquals(Optional.of(second.identifier()), svc.claim(TIMEOUT).map(DeletionJob::identifier),
                    "Check that a job that another worker is claiming is skipped");
            assertEquals(first, svc.create(TARGET, AGENT, null, null, BASE_URL),
                    "Check that a request doesn't wait for a worker");
            conn.rollback();
        }
        assertEquals(Optional.of(first.identifier()), svc.claim(TIMEOUT).map(DeletionJob::identifier),
                "Check that the job is available again");
    }

    private static DBDeletionJobService buildService() {
        final DBDeletionJobService service = new DBDeletionJobService();
        service.ds = DBTestUtils.setupDatabase();
        return service;
    }
}

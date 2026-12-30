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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.postgresql.ds.PGSimpleDataSource;

/**
 * Tests for the member count that the database maintains.
 */
@DisabledOnOs(WINDOWS)
class MemberCountTest {

    private static final String INSERT
        = "INSERT INTO resource (subject, interaction_model, modified, is_part_of) VALUES (?, 'type', 0, ?)";

    @Test
    void testExistingMembers() {
        final DataSource ds = migrate("count_existing", "3");
        DBQueries.update(ds, INSERT, "root", null);
        DBQueries.update(ds, INSERT, "container", "root");
        DBQueries.update(ds, INSERT, "empty", "root");
        DBQueries.update(ds, INSERT, "member", "container");

        migrate("count_existing", "latest");
        assertEquals(2L, getCount(ds, "root"), "Check the count of the root");
        assertEquals(1L, getCount(ds, "container"), "Check the count of a container");
        assertEquals(0L, getCount(ds, "empty"), "Check the count of an empty container");
    }

    @Test
    void testRowChanges() throws Exception {
        final DataSource ds = migrate("count_changes", "latest");
        DBQueries.update(ds, INSERT, "from", null);
        DBQueries.update(ds, INSERT, "to", null);
        DBQueries.update(ds, INSERT, "member", "from");
        DBQueries.update(ds, "UPDATE resource SET is_part_of = 'to' WHERE subject = 'member'");
        assertEquals(0L, getCount(ds, "from"), "Check the count of the old parent");
        assertEquals(1L, getCount(ds, "to"), "Check the count of the new parent");

        try (final Connection conn = ds.getConnection()) {
            conn.setAutoCommit(false);
            DBQueries.update(conn, INSERT, "other", "to");
            conn.rollback();
        }
        assertEquals(1L, getCount(ds, "to"), "Check the count after a rollback");

        DBQueries.update(ds, "DELETE FROM resource WHERE subject = 'member'");
        assertEquals(0L, getCount(ds, "to"), "Check the count after removing the row");
    }

    @Test
    void testSharedTransaction() throws Exception {
        final DataSource ds = migrate("count_transaction", "latest");
        DBQueries.update(ds, INSERT, "earlier", "last");
        try (final Connection conn = ds.getConnection()) {
            conn.setAutoCommit(false);
            DBQueries.update(conn, INSERT, "first", null);
            DBQueries.update(conn, INSERT, "member-1", "first");
            DBQueries.update(conn, INSERT, "member-2", "last");
            DBQueries.update(conn, INSERT, "last", null);
            conn.commit();
        }
        assertEquals(1L, getCount(ds, "first"), "Check a container that was created before its member");
        assertEquals(2L, getCount(ds, "last"), "Check a container that was created after its members");
    }

    @Test
    void testConcurrentMembers() throws Exception {
        final int writers = 8;
        final int members = 25;
        final DataSource ds = migrate("count_concurrent", "latest");
        DBQueries.update(ds, INSERT, "container", null);
        try (final ExecutorService executor = Executors.newFixedThreadPool(writers)) {
            final List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < writers; i++) {
                final String prefix = "member-" + i + "-";
                results.add(executor.submit(() -> {
                    for (int j = 0; j < members; j++) {
                        DBQueries.update(ds, INSERT, prefix + j, "container");
                    }
                }));
            }
            for (final Future<?> result : results) {
                result.get();
            }
        }
        assertEquals((long) writers * members, getCount(ds, "container"), "Check the count after concurrent writes");
    }

    private static long getCount(final DataSource ds, final String subject) {
        return DBQueries.query(ds, "SELECT member_count FROM resource WHERE subject = ?", rs -> rs.getLong(1),
                subject).get(0);
    }

    /*
     * Migrate a schema of its own, so that these tests don't affect the others.
     */
    private static DataSource migrate(final String schema, final String version) {
        final PGSimpleDataSource shared = (PGSimpleDataSource) DBTestUtils.setupDatabase();
        final PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setURL(shared.getURL());
        ds.setUser(shared.getUser());
        ds.setPassword(shared.getPassword());
        ds.setCurrentSchema(schema);
        Flyway.configure().dataSource(ds).defaultSchema(schema).target(version).load().migrate();
        return ds;
    }
}

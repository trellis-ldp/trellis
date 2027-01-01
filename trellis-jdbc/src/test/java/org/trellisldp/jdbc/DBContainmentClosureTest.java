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

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.condition.OS.WINDOWS;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.jdbc.DBTestUtils.migrate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.api.DefaultIdentifierService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.LDP;

/**
 * Tests for the table with the ancestors of every resource.
 */
@DisabledOnOs(WINDOWS)
class DBContainmentClosureTest {

    private static final String INSERT = "INSERT INTO resource (subject, interaction_model, modified, is_part_of, "
        + "deleted) VALUES (?, 'type', 0, ?, ?)";
    private static final String ROOT = "trellis:data/";
    private static final String A = ROOT + "a";
    private static final String B = A + "/b";
    private static final String C = B + "/c";

    /** A pair of resources, in a form that is easy to compare. */
    private record Pair(String ancestor, String descendant, int depth) { }

    @Test
    void testChanges() {
        final DataSource ds = migrate("closure_changes", "latest");
        final DBResourceService svc = buildService(ds);
        create(svc, A, ROOT);
        create(svc, B, A);
        create(svc, C, B);
        create(svc, ROOT + "other", ROOT);
        // This is the root of another storage
        create(svc, "trellis:data/storage", null);
        create(svc, "trellis:data/storage/a", "trellis:data/storage");
        assertEquals(List.of(new Pair(C, C, 0), new Pair(B, C, 1), new Pair(A, C, 2), new Pair(ROOT, C, 3)),
                getAncestors(ds, C), "Check a nested resource");
        assertEquals(2, getAncestors(ds, "trellis:data/storage/a").size(), "Check that the chain ends at the storage");
        assertMatchesContainment(ds);

        svc.replace(metadata(B, A), DatasetGraphFactory.create());
        svc.replace(metadata(ROOT, null), DatasetGraphFactory.create());
        svc.touch(createIRI(A));
        assertEquals(3, getAncestors(ds, B).size(), "Check a replaced resource");
        assertMatchesContainment(ds);

        final Metadata nonEmpty = metadata(B, A);
        assertThrows(StorageConflictException.class, () -> svc.delete(nonEmpty));
        assertEquals(3, getAncestors(ds, B).size(), "Check a resource that could not be deleted");

        svc.delete(metadata(C, B));
        svc.delete(metadata(C, B));
        svc.delete(metadata(B, A));
        assertEquals(List.of(), getAncestors(ds, C), "Check a deleted resource");
        assertEquals(List.of(), getAncestors(ds, B), "Check a deleted container");
        assertMatchesContainment(ds);

        create(svc, B, A);
        create(svc, C, B);
        assertEquals(4, getAncestors(ds, C).size(), "Check a resource that was created again");
        assertMatchesContainment(ds);
    }

    @Test
    void testMissingParent() {
        final DataSource ds = migrate("closure_missing", "latest");
        final DBResourceService svc = buildService(ds);
        assertThrows(StorageConflictException.class, () -> create(svc, B, A), "Check a parent that does not exist");
        assertEquals(MISSING_RESOURCE, svc.get(createIRI(B)), "Check that nothing was stored");

        DBQueries.update(ds, INSERT, A, ROOT, false);
        assertThrows(TrellisRuntimeException.class, () -> create(svc, B, A), "Check a parent without ancestors");
        assertEquals(MISSING_RESOURCE, svc.get(createIRI(B)), "Check that nothing was stored");
    }

    @Test
    void testReplaceDeletedResource() {
        final DataSource ds = migrate("closure_replace", "latest");
        final DBResourceService svc = buildService(ds);
        create(svc, A, ROOT);
        svc.delete(metadata(A, ROOT));
        final Metadata metadata = metadata(A, ROOT);
        assertThrows(StorageConflictException.class, () -> svc.replace(metadata, DatasetGraphFactory.create()));
        assertEquals(DELETED_RESOURCE, svc.get(createIRI(A)), "Check that the resource is still deleted");
    }

    @Test
    void testConcurrentChanges() throws Exception {
        final DataSource ds = migrate("closure_concurrent", "latest");
        final DBResourceService svc = buildService(ds);
        final int writers = 4;
        final Set<Boolean> outcomes = new HashSet<>();
        try (final ExecutorService executor = Executors.newFixedThreadPool(writers)) {
            for (int i = 0; i < 50; i++) {
                // The deletion is the fastest of these requests, so it starts later each time
                final long delay = i * 200_000L;
                final String container = ROOT + "container-" + i;
                final String child = container + "/child";
                create(svc, container, ROOT);
                // Two requests create the same resource. The others delete the container and create another resource.
                final CyclicBarrier barrier = new CyclicBarrier(writers);
                final List<Runnable> tasks = List.of(() -> create(svc, child, container),
                        () -> create(svc, child, container),
                        () -> {
                            LockSupport.parkNanos(delay);
                            svc.delete(metadata(container, ROOT));
                        },
                        () -> create(svc, container + "/other", container));
                final List<Future<Boolean>> results = tasks.stream().map(task -> executor.submit(() -> {
                    barrier.await();
                    return succeeds(task);
                })).toList();
                final List<Boolean> succeeded = IntStream.range(0, writers).mapToObj(j -> get(results.get(j))).toList();
                assertEquals(succeeded.get(0), succeeded.get(1), "Check that both requests have the same result");
                outcomes.add(succeeded.get(2));
                assertEquals(succeeded.get(0), !succeeded.get(2), "Check that the container has members or is deleted");
            }
        }
        assertTrue(outcomes.contains(false), "Check that some of the containers were not deleted");
        assertMatchesContainment(ds);
    }

    private static boolean get(final Future<Boolean> result) {
        try {
            return result.get(10, SECONDS);
        } catch (final Exception ex) {
            throw new AssertionError("A concurrent request failed", ex);
        }
    }

    private static boolean succeeds(final Runnable task) {
        try {
            task.run();
            return true;
        } catch (final StorageConflictException ex) {
            return false;
        }
    }

    /*
     * Build the closure again from the record of containment, and compare it to the table.
     */
    private static void assertMatchesContainment(final DataSource ds) {
        final List<Pair> expected = DBQueries.query(ds, """
            WITH RECURSIVE below (ancestor, descendant, depth) AS (
                SELECT subject, subject, 0 FROM resource WHERE NOT deleted
                UNION ALL
                SELECT b.ancestor, r.subject, b.depth + 1 FROM below AS b
                    INNER JOIN resource AS r ON r.is_part_of = b.descendant WHERE NOT r.deleted
            )
            SELECT * FROM below ORDER BY descendant, depth""", DBContainmentClosureTest::toPair);
        final List<Pair> actual = DBQueries.query(ds, """
            SELECT a.subject, d.subject, c.depth FROM resource_closure AS c
                INNER JOIN resource AS a ON a.id = c.ancestor_id INNER JOIN resource AS d ON d.id = c.descendant_id
                ORDER BY d.subject, c.depth""", DBContainmentClosureTest::toPair);
        assertEquals(expected, actual, "Check that the closure matches the hierarchy");
    }

    private static List<Pair> getAncestors(final DataSource ds, final String subject) {
        return DBQueries.query(ds, """
            SELECT a.subject, d.subject, c.depth FROM resource_closure AS c
                INNER JOIN resource AS a ON a.id = c.ancestor_id INNER JOIN resource AS d ON d.id = c.descendant_id
                WHERE d.subject = ? ORDER BY c.depth""", DBContainmentClosureTest::toPair, subject);
    }

    private static Pair toPair(final ResultSet rs) throws SQLException {
        return new Pair(rs.getString(1), rs.getString(2), rs.getInt(3));
    }

    private static void create(final DBResourceService svc, final String identifier, final String container) {
        svc.create(metadata(identifier, container), DatasetGraphFactory.create());
    }

    private static Metadata metadata(final String identifier, final String container) {
        final Node parent = container != null ? createIRI(container) : null;
        return Metadata.builder(createIRI(identifier)).interactionModel(LDP.BasicContainer).container(parent).build();
    }

    private static DBResourceService buildService(final DataSource ds) {
        final DBResourceService svc = new DBResourceService();
        svc.ds = ds;
        svc.extensionConfig = Optional.empty();
        svc.batchSize = 1000;
        svc.idService = new DefaultIdentifierService();
        svc.init();
        return svc;
    }
}

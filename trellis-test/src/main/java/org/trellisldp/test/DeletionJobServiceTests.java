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
package org.trellisldp.test;

import static java.time.Instant.now;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJob.State;
import org.trellisldp.api.DeletionJobService;

/**
 * Tests for every {@link DeletionJobService}.
 */
public interface DeletionJobServiceTests {

    Duration TIMEOUT = Duration.ofMinutes(5);

    String CLIENT = "https://app.example/id";

    String BASE_URL = "https://example.com/";

    Node AGENT = createURI("https://example.com/agent");

    Node TARGET = createURI(TRELLIS_DATA_PREFIX + "container");

    /**
     * Get the service to test.
     * @return the service
     */
    DeletionJobService getDeletionJobService();

    /**
     * Remove the jobs of other tests, which may use the same storage.
     */
    @BeforeEach
    default void removeJobs() {
        final DeletionJobService svc = getDeletionJobService();
        Optional<DeletionJob> job = svc.claim(Duration.ZERO);
        while (job.isPresent()) {
            assertTrue(svc.succeed(job.get()), "Check that a job can be finished");
            job = svc.claim(Duration.ZERO);
        }
        svc.removeFinished(now().plus(Duration.ofDays(1)));
    }

    @Test
    default void testCreateJob() {
        final DeletionJobService svc = getDeletionJobService();
        final Node user = createURI("https://example.com/user");
        final Instant before = now().minusSeconds(60);
        final DeletionJob job = svc.create(TARGET, AGENT, user, CLIENT, BASE_URL);
        assertEquals(TARGET, job.target(), "Check the target");
        assertEquals(AGENT, job.agent(), "Check the agent");
        assertEquals(of(user), job.delegatedBy(), "Check the delegating user");
        assertEquals(of(CLIENT), job.clientIdentifier(), "Check the client");
        assertEquals(BASE_URL, job.baseUrl(), "Check the base URL");
        assertEquals(State.PENDING, job.state(), "Check the state");
        assertEquals(0L, job.checked(), "Check the number of checked resources");
        assertEquals(0L, job.deleted(), "Check the number of deleted resources");
        assertEquals(empty(), job.error(), "Check that there is no error");
        assertTrue(job.created().isAfter(before), "Check the creation date");
        assertEquals(empty(), job.finished(), "Check that there is no finish date");
        assertEquals(empty(), job.claim(), "Check that there is no claim");
        assertEquals(of(job), svc.get(job.identifier()), "Check the stored job");
        assertEquals(empty(), svc.get(UUID.randomUUID()), "Check a job that doesn't exist");
    }

    @Test
    default void testExistingJob() {
        final DeletionJobService svc = getDeletionJobService();
        final DeletionJob job = svc.create(TARGET, AGENT, null, null, BASE_URL);
        assertEquals(empty(), job.delegatedBy(), "Check that there is no delegating user");
        assertEquals(empty(), job.clientIdentifier(), "Check that there is no client");
        assertEquals(job, svc.create(TARGET, createURI("https://example.com/other"), null, null, BASE_URL),
                "Check a pending job");
        awaitLaterThan(job);
        final DeletionJob other = svc.create(createURI(TARGET.getURI() + "/child"), AGENT, null, null, BASE_URL);
        assertNotEquals(job.identifier(), other.identifier(), "Check a different target");

        final DeletionJob claimed = svc.claim(TIMEOUT).orElseThrow();
        assertEquals(claimed, svc.create(TARGET, AGENT, null, null, BASE_URL), "Check a running job");
        assertTrue(svc.succeed(claimed), "Check that the job can be finished");
        final DeletionJob next = svc.create(TARGET, AGENT, null, null, BASE_URL);
        assertNotEquals(job.identifier(), next.identifier(), "Check that a finished job is not used again");
        assertEquals(State.PENDING, next.state(), "Check the state of the new job");
    }

    @Test
    default void testClaimJob() {
        final DeletionJobService svc = getDeletionJobService();
        assertEquals(empty(), svc.claim(TIMEOUT), "Check that there is nothing to claim");
        final DeletionJob first = svc.create(TARGET, AGENT, null, null, BASE_URL);
        awaitLaterThan(first);
        final DeletionJob second = svc.create(createURI(TARGET.getURI() + "/child"), AGENT, null, null, BASE_URL);

        final DeletionJob claimed = svc.claim(TIMEOUT).orElseThrow();
        assertEquals(first.identifier(), claimed.identifier(), "Check that the oldest job is first");
        assertEquals(State.RUNNING, claimed.state(), "Check the state");
        assertTrue(claimed.claim().isPresent(), "Check that there is a claim");
        assertEquals(of(claimed), svc.get(first.identifier()), "Check the stored job");
        assertEquals(second.identifier(), svc.claim(TIMEOUT).orElseThrow().identifier(), "Check the next job");
        assertEquals(empty(), svc.claim(TIMEOUT), "Check that a running job can't be claimed");
    }

    @Test
    default void testExpiredClaim() {
        final DeletionJobService svc = getDeletionJobService();
        svc.create(TARGET, AGENT, null, null, BASE_URL);
        final DeletionJob expired = svc.claim(TIMEOUT).orElseThrow();
        assertTrue(svc.recordProgress(expired, 10L, 3L), "Check that progress can be recorded");

        final DeletionJob claimed = svc.claim(Duration.ZERO).orElseThrow();
        assertEquals(expired.identifier(), claimed.identifier(), "Check that the job was taken over");
        assertNotEquals(expired.claim(), claimed.claim(), "Check that the claim is new");
        assertEquals(10L, claimed.checked(), "Check the number of checked resources");
        assertEquals(3L, claimed.deleted(), "Check the number of deleted resources");

        assertFalse(svc.recordProgress(expired, 20L, 20L), "Recorded progress with an old claim!");
        assertFalse(svc.succeed(expired), "Finished a job with an old claim!");
        assertFalse(svc.fail(expired, "error"), "Failed a job with an old claim!");
        assertEquals(of(claimed), svc.get(claimed.identifier()), "Check that nothing was changed");
        assertTrue(svc.recordProgress(claimed, 12L, 5L), "Check that the new claim works");
    }

    @Test
    default void testFinishJob() {
        final DeletionJobService svc = getDeletionJobService();
        assertFalse(svc.succeed(svc.create(TARGET, AGENT, null, null, BASE_URL)), "Finished a job without a claim!");
        final DeletionJob first = svc.claim(TIMEOUT).orElseThrow();
        assertTrue(svc.recordProgress(first, 4L, 4L), "Check that progress can be recorded");
        assertTrue(svc.succeed(first), "Check that the job can succeed");
        final DeletionJob succeeded = svc.get(first.identifier()).orElseThrow();
        assertEquals(State.SUCCEEDED, succeeded.state(), "Check the state of a job that succeeded");
        assertEquals(4L, succeeded.deleted(), "Check that the progress was kept");
        assertTrue(succeeded.finished().isPresent(), "Check the finish date of a job that succeeded");
        assertFalse(svc.recordProgress(first, 5L, 5L), "Recorded progress for a finished job!");

        svc.create(TARGET, AGENT, null, null, BASE_URL);
        final DeletionJob second = svc.claim(TIMEOUT).orElseThrow();
        final String error = "Can't delete \"a\\b\" } ;\n ?now";
        assertTrue(svc.fail(second, error), "Check that the job can fail");
        final DeletionJob failed = svc.get(second.identifier()).orElseThrow();
        assertEquals(State.FAILED, failed.state(), "Check the state of a job that failed");
        assertEquals(of(error), failed.error(), "Check the error");
        assertTrue(failed.finished().isPresent(), "Check the finish date of a job that failed");
        assertEquals(empty(), svc.claim(Duration.ZERO), "Check that a finished job can't be claimed");
    }

    @Test
    default void testRemoveFinished() {
        final DeletionJobService svc = getDeletionJobService();
        final DeletionJob finished = svc.create(TARGET, AGENT, null, null, BASE_URL);
        svc.succeed(svc.claim(TIMEOUT).orElseThrow());
        final DeletionJob pending = svc.create(TARGET, AGENT, null, null, BASE_URL);

        svc.removeFinished(now().minus(Duration.ofDays(1)));
        assertTrue(svc.get(finished.identifier()).isPresent(), "Check that a recent job is kept");
        svc.removeFinished(now().plus(Duration.ofDays(1)));
        assertEquals(empty(), svc.get(finished.identifier()), "Check that an old job is removed");
        assertEquals(of(pending), svc.get(pending.identifier()), "Check that an unfinished job is kept");
    }

    @Test
    default void testConcurrentWorkers() throws Exception {
        final DeletionJobService svc = getDeletionJobService();
        final int workers = 4;
        final int jobs = 20;
        final List<UUID> created = runAll(workers, () -> {
            final List<UUID> ids = new ArrayList<>();
            for (int i = 0; i < jobs; i++) {
                ids.add(svc.create(createURI(TARGET.getURI() + i), AGENT, null, null, BASE_URL).identifier());
            }
            return ids;
        });
        assertEquals(jobs, new HashSet<>(created).size(), "Check that there is one job for each target");

        final List<UUID> claimed = runAll(workers, () -> {
            final List<UUID> ids = new ArrayList<>();
            Optional<DeletionJob> job = svc.claim(TIMEOUT);
            while (job.isPresent()) {
                ids.add(job.get().identifier());
                job = svc.claim(TIMEOUT);
            }
            return ids;
        });
        assertEquals(jobs, claimed.size(), "Check that each job is claimed once");
        assertEquals(new HashSet<>(created), new HashSet<>(claimed), "Check that every job is claimed");
    }

    private static List<UUID> runAll(final int workers, final Callable<List<UUID>> task) throws Exception {
        final List<UUID> results = new ArrayList<>();
        try (final ExecutorService executor = Executors.newFixedThreadPool(workers)) {
            final List<Callable<List<UUID>>> tasks = new ArrayList<>();
            for (int i = 0; i < workers; i++) {
                tasks.add(task);
            }
            for (final Future<List<UUID>> result : executor.invokeAll(tasks)) {
                results.addAll(result.get());
            }
        }
        return results;
    }

    /**
     * Wait until a new job is later than another one. On some systems, two jobs can otherwise have the same time, and
     * then they have no order.
     */
    private static void awaitLaterThan(final DeletionJob job) {
        await().until(() -> now().isAfter(job.created()));
    }
}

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
package org.trellisldp.lws;

import static java.util.Collections.synchronizedList;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.trellisldp.lws.LwsAddressing.Tenancy.SINGLE;

import io.smallrye.config.SmallRyeConfigBuilder;

import jakarta.enterprise.event.Shutdown;
import jakarta.enterprise.event.Startup;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.eclipse.microprofile.config.Config;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.trellisldp.api.AuthorizationService;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJob.State;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Notification;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.http.DefaultAuditService;
import org.trellisldp.test.InMemoryDeletionJobService;
import org.trellisldp.test.InMemoryResourceService;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.LDP;

class DeletionWorkerTest {

    private static final String BASE_URL = "https://example.com/";
    private static final Node AGENT = createURI(BASE_URL + "storage/user");
    private static final Node PARENT = createURI("trellis:data/storage");
    private static final Node TARGET = createURI("trellis:data/storage/target");
    private static final Node CHILD = createURI("trellis:data/storage/target/child");
    private static final Node BINARY = createURI("file:///binary");

    private final ResourceService resourceService = spy(new InMemoryResourceService());
    private final DeletionJobService jobService = spy(new InMemoryDeletionJobService());
    private final BinaryService binaryService = mock(BinaryService.class);
    private final Set<Node> denied = new HashSet<>();
    private final List<Session> sessions = new ArrayList<>();
    private final List<Notification> notifications = synchronizedList(new ArrayList<>());
    private final AuthorizationService authorizationService = (identifier, session) -> {
        sessions.add(session);
        return !denied.contains(identifier);
    };

    private DeletionWorker worker;

    @BeforeEach
    void setUp() {
        worker = createWorker(true, Duration.ofMillis(20));
        create(PARENT, null, LDP.BasicContainer);
        create(TARGET, PARENT, LDP.BasicContainer);
        create(CHILD, TARGET, LDP.BasicContainer);
    }

    @Test
    void deleteSubtree() {
        // More than one page of members and more than one transaction
        IntStream.range(0, 250).forEach(i -> create(member(TARGET, i), TARGET, LDP.NonRDFSource));
        IntStream.range(0, 100).forEach(i -> create(member(CHILD, i), CHILD, LDP.NonRDFSource));
        final Node sibling = createURI(TARGET.getURI() + "2");
        create(sibling, PARENT, LDP.NonRDFSource);

        final DeletionJob job = run();
        assertEquals(State.SUCCEEDED, job.state());
        assertEquals(352L, job.checked());
        assertEquals(352L, job.deleted());
        assertEquals(List.of(sibling), members(PARENT));

        // Every member comes before its container, and the parent is updated once at the end
        final List<String> deleted = urls(AS.Delete);
        assertEquals(352, new HashSet<>(deleted).size());
        assertEquals(352, deleted.size());
        assertEquals(BASE_URL + "storage/target", deleted.get(351));
        assertTrue(IntStream.range(0, 100).allMatch(i -> deleted.indexOf(BASE_URL + "storage/target/child/m" + i)
                    < deleted.indexOf(BASE_URL + "storage/target/child")));
        assertEquals(List.of(BASE_URL + "storage/"), urls(AS.Update));
        assertTrue(notifications.get(352).getTypes().contains(AS.Update), "Check that the parent is last");
        verify(resourceService).touch(PARENT);
        assertTrue(notifications.stream().allMatch(n -> n.getAgents().contains(AGENT)));
        // A user of this server has an internal identifier in access rules
        assertTrue(sessions.stream().allMatch(s -> "trellis:data/storage/user".equals(s.getAgent().getURI())));
    }

    @Test
    void deleteSingleResource() {
        final Node member = member(CHILD, 1);
        create(member, CHILD, LDP.NonRDFSource);
        final String client = "https://app.example/id";
        jobService.create(member, AGENT, createURI("https://example.org/user"), client, BASE_URL);
        worker.runJobs();
        assertEquals(List.of(), members(CHILD));
        assertEquals(List.of(CHILD), members(TARGET));
        assertEquals(Optional.of(createURI("https://example.org/user")), sessions.get(0).getDelegatedBy());
        assertEquals(Optional.of(client), sessions.get(0).getClientIdentifier());
        verify(binaryService).purgeContent(BINARY);
    }

    @Test
    void missingTarget() {
        final DeletionJob job = jobService.create(member(TARGET, 1), AGENT, null, null, BASE_URL);
        worker.runJobs();
        assertEquals(State.SUCCEEDED, find(job).state());
        assertEquals(0L, find(job).deleted());
        assertEquals(List.of(), notifications);
    }

    @Test
    void notAllowed() {
        create(member(CHILD, 1), CHILD, LDP.NonRDFSource);
        denied.add(TARGET);
        final DeletionJob job = run();
        assertEquals(State.FAILED, job.state());
        assertEquals(Optional.of("The agent may not delete every resource. Nothing was deleted"), job.error());
        verify(resourceService, never()).delete(any());
        assertEquals(List.of(), notifications);
    }

    @Test
    void permissionRemovedDuringJob() {
        create(member(CHILD, 1), CHILD, LDP.NonRDFSource);
        create(member(CHILD, 2), CHILD, LDP.NonRDFSource);
        doAnswer(inv -> {
            denied.add(member(CHILD, 2));
            return inv.callRealMethod();
        }).when(resourceService).delete(any());
        final DeletionJob job = run();
        assertEquals(State.FAILED, job.state());
        assertEquals(Optional.of("The agent may not delete every resource. Some resources were deleted"), job.error());
        assertEquals(1L, job.deleted());
        assertEquals(List.of(member(CHILD, 2)), members(CHILD));
        // The listing of the container has changed
        verify(resourceService).touch(CHILD);
        verify(resourceService, never()).touch(PARENT);
        assertEquals(List.of(), urls(AS.Update));
    }

    @Test
    void memberAddedDuringJob() {
        create(member(CHILD, 1), CHILD, LDP.NonRDFSource);
        doAnswer(inv -> {
            create(member(CHILD, 2), CHILD, LDP.NonRDFSource);
            return inv.callRealMethod();
        }).doCallRealMethod().when(resourceService).delete(any());
        final DeletionJob job = run();
        assertEquals(State.SUCCEEDED, job.state());
        assertEquals(4L, job.deleted());
        assertEquals(List.of(), members(PARENT));
    }

    @Test
    void conflictDuringDeletion() {
        doThrow(new StorageConflictException("Conflict")).doCallRealMethod().when(resourceService)
            .delete(argThat(md -> CHILD.equals(md.getIdentifier())));
        assertEquals(State.SUCCEEDED, run().state());
        assertEquals(List.of(), members(PARENT));
    }

    @Test
    void containerIsNeverEmpty() {
        doThrow(new StorageConflictException("Conflict")).when(resourceService)
            .delete(argThat(md -> CHILD.equals(md.getIdentifier())));
        final DeletionJob job = run();
        assertEquals(State.FAILED, job.state());
        assertEquals(Optional.of("Other clients keep adding resources to a container"), job.error());
        verify(resourceService, times(DeletionWorker.MAX_ATTEMPTS)).delete(any());
        assertEquals(List.of(TARGET), members(PARENT));
    }

    @Test
    void claimLostDuringCheck() {
        doReturn(false).when(jobService).recordProgress(any(), anyLong(), anyLong());
        assertEquals(State.RUNNING, run().state());
        verify(resourceService, never()).delete(any());
        verify(jobService, never()).fail(any(), any());
    }

    @Test
    void claimLostDuringDeletion() {
        doCallRealMethod().doReturn(false).when(jobService).recordProgress(any(), anyLong(), anyLong());
        assertEquals(State.RUNNING, run().state());
        verify(resourceService, never()).delete(any());
        verify(jobService, never()).succeed(any());
        verify(jobService, never()).fail(any(), any());
    }

    @Test
    void continueJob() {
        final DeletionJob job = jobService.create(TARGET, AGENT, null, null, BASE_URL);
        final DeletionJob abandoned = jobService.claim(Duration.ZERO).orElseThrow();
        assertTrue(jobService.recordProgress(abandoned, 7L, 5L));
        // The claim has not expired yet
        worker.runJobs();
        assertEquals(State.RUNNING, find(job).state());

        final Optional<DeletionJob> claimed = jobService.claim(Duration.ZERO);
        doReturn(claimed, Optional.empty()).when(jobService).claim(any());
        worker.runJobs();
        assertEquals(State.SUCCEEDED, find(job).state());
        assertEquals(7L, find(job).checked());
        assertEquals(7L, find(job).deleted());
    }

    @Test
    void unexpectedError() {
        final Node other = createURI("trellis:data/storage/other");
        create(other, PARENT, LDP.BasicContainer);
        doThrow(new TrellisRuntimeException("Secret details")).when(resourceService)
            .delete(argThat(md -> CHILD.equals(md.getIdentifier())));
        final DeletionJob job = jobService.create(TARGET, AGENT, null, null, BASE_URL);
        final DeletionJob next = jobService.create(other, AGENT, null, null, BASE_URL);
        worker.runJobs();
        assertEquals(State.FAILED, find(job).state());
        assertEquals(Optional.of("An unexpected error occurred"), find(job).error());
        // The next job still runs
        assertEquals(State.SUCCEEDED, find(next).state());
    }

    @Test
    void storageNotAvailable() {
        doThrow(new TrellisRuntimeException("Expected")).when(jobService).claim(any());
        assertDoesNotThrow(worker::runJobs, "An exception would end the schedule");
    }

    @Test
    void purgeContent() {
        create(member(CHILD, 1), CHILD, LDP.NonRDFSource);
        doThrow(new TrellisRuntimeException("Expected")).when(binaryService).purgeContent(BINARY);
        assertEquals(State.SUCCEEDED, run().state());
        verify(binaryService).purgeContent(BINARY);
    }

    @Test
    void keepContent() {
        worker = createWorker(false, Duration.ofMillis(20));
        create(member(CHILD, 1), CHILD, LDP.NonRDFSource);
        assertEquals(State.SUCCEEDED, run().state());
        verifyNoInteractions(binaryService);
    }

    @Test
    void schedule() throws InterruptedException {
        final CountDownLatch finished = new CountDownLatch(1);
        doAnswer(inv -> {
            final Object result = inv.callRealMethod();
            finished.countDown();
            return result;
        }).when(jobService).succeed(any());
        worker.onStartup(new Startup());
        jobService.create(TARGET, AGENT, null, null, BASE_URL);
        assertTrue(finished.await(10, TimeUnit.SECONDS), "Check that the worker finds the job");
        worker.onShutdown(new Shutdown());

        final DeletionJob job = jobService.create(PARENT, AGENT, null, null, BASE_URL);
        worker.runJobs();
        assertEquals(State.PENDING, find(job).state(), "Check that a stopped worker does not start a job");
    }

    @Test
    void newJob() throws InterruptedException {
        // The schedule would be too slow for this test
        worker = createWorker(true, Duration.ofHours(1));
        final CountDownLatch finished = new CountDownLatch(1);
        doAnswer(inv -> {
            final Object result = inv.callRealMethod();
            finished.countDown();
            return result;
        }).when(jobService).succeed(any());
        final DeletionJob job = jobService.create(TARGET, AGENT, null, null, BASE_URL);
        assertDoesNotThrow(() -> worker.onCreated(job), "Check an event before the worker starts");
        worker.onStartup(new Startup());
        worker.onCreated(job);
        assertTrue(finished.await(10, TimeUnit.SECONDS), "Check that the worker runs the job at once");
        worker.onShutdown(new Shutdown());
        assertDoesNotThrow(() -> worker.onCreated(job), "Check an event after the worker stops");
    }

    @Test
    void removeFinishedJobs() {
        final Instant start = Instant.now();
        worker.removeFinishedJobs();
        final ArgumentCaptor<Instant> before = ArgumentCaptor.forClass(Instant.class);
        verify(jobService).removeFinished(before.capture());
        assertFalse(before.getValue().isBefore(start.minus(Duration.ofHours(1))));
        assertFalse(before.getValue().isAfter(Instant.now().minus(Duration.ofHours(1))));

        doThrow(new TrellisRuntimeException("Expected")).when(jobService).removeFinished(any());
        assertDoesNotThrow(worker::removeFinishedJobs);
    }

    @Test
    void removeFinishedJobsOnSchedule() throws InterruptedException {
        final CountDownLatch removed = new CountDownLatch(1);
        doAnswer(inv -> {
            removed.countDown();
            return inv.callRealMethod();
        }).when(jobService).removeFinished(any());
        worker.onStartup(new Startup());
        assertTrue(removed.await(10, TimeUnit.SECONDS));
        worker.onShutdown(new Shutdown());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1H", "P1DT", "tomorrow"})
    void invalidRetention(final String value) {
        final Config config = retention(value);
        assertThrows(IllegalArgumentException.class, () -> new DeletionWorker(config));
    }

    @Test
    void validRetention() {
        final Config config = retention("P7D");
        assertDoesNotThrow(() -> new DeletionWorker(config));
        assertDoesNotThrow(() -> new DeletionWorker());
    }

    private static Config retention(final String value) {
        return new SmallRyeConfigBuilder()
            .withDefaultValue(DeletionWorker.CONFIG_LWS_OPERATION_RETENTION, value).build();
    }

    @Test
    void stopDuringJob() {
        doAnswer(inv -> {
            worker.onShutdown(new Shutdown());
            return inv.callRealMethod();
        }).when(jobService).claim(any());
        assertEquals(State.RUNNING, run().state(), "Check that another worker can continue");
        verify(resourceService, never()).delete(any());
        verify(jobService, never()).fail(any(), any());
    }

    @Test
    void emptySubtree() {
        final Subtree subtree = new Subtree(resourceService, CHILD);
        assertEquals(CHILD, subtree.next());
        assertFalse(subtree.hasNext());
        assertThrows(NoSuchElementException.class, subtree::next);
        verify(resourceService).getMembers(eq(CHILD), eq(null), anyInt());
    }

    private DeletionJob run() {
        final DeletionJob job = jobService.create(TARGET, AGENT, null, null, BASE_URL);
        worker.runJobs();
        return find(job);
    }

    private DeletionJob find(final DeletionJob job) {
        return jobService.get(job.identifier()).orElseThrow();
    }

    private DeletionWorker createWorker(final boolean purge, final Duration interval) {
        final ChangeRecorder recorder = new ChangeRecorder();
        recorder.resourceService = resourceService;
        recorder.auditService = new DefaultAuditService();
        recorder.notificationService = notifications::add;
        recorder.addressing = new LwsAddressing(SINGLE, "storage", Map.of());
        final DeletionBatch batch = new DeletionBatch();
        batch.resourceService = resourceService;
        batch.jobService = jobService;
        batch.authorizationService = authorizationService;
        batch.recorder = recorder;
        final DeletionWorker created = new DeletionWorker(purge, interval, Duration.ofHours(1));
        created.resourceService = resourceService;
        created.jobService = jobService;
        created.binaryService = binaryService;
        created.authorizationService = authorizationService;
        created.batch = batch;
        return created;
    }

    private void create(final Node identifier, final Node container, final Node model) {
        final Metadata.Builder metadata = Metadata.builder(identifier).interactionModel(model);
        if (container != null) {
            metadata.container(container);
        }
        if (LDP.NonRDFSource.equals(model)) {
            metadata.binary(BinaryMetadata.builder(BINARY).build());
        }
        resourceService.create(metadata.build(), DatasetGraphFactory.create());
    }

    private List<Node> members(final Node container) {
        return resourceService.getMembers(container, null, 1000).stream().map(m -> m.identifier()).toList();
    }

    private List<String> urls(final Node type) {
        return notifications.stream().filter(n -> n.getTypes().contains(type)).map(Notification::getObject)
            .flatMap(Optional::stream).map(Node::getURI).toList();
    }

    private static Node member(final Node container, final int index) {
        return createURI(container.getURI() + "/m" + index);
    }
}

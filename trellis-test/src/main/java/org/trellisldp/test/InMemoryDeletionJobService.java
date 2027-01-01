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
import static java.util.UUID.randomUUID;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.apache.jena.graph.Node;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJob.State;
import org.trellisldp.api.DeletionJobService;

/**
 * A {@link DeletionJobService} that stores its jobs in memory, for testing.
 */
public class InMemoryDeletionJobService implements DeletionJobService {

    // These are in the order in which the jobs were created
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    @Override
    public synchronized DeletionJob create(final Node target, final Node agent, final Node delegatedBy,
            final String clientIdentifier, final String baseUrl) {
        return entries.values().stream().map(Entry::job)
            .filter(job -> job.finished().isEmpty() && job.target().equals(target)).findFirst()
            .orElseGet(() -> store(new DeletionJob(randomUUID(), target, agent, Optional.ofNullable(delegatedBy),
                            Optional.ofNullable(clientIdentifier), baseUrl, State.PENDING, 0L, 0L, Optional.empty(),
                            now(), Optional.empty(), Optional.empty())));
    }

    @Override
    public synchronized Optional<DeletionJob> get(final UUID identifier) {
        return Optional.ofNullable(entries.get(identifier)).map(Entry::job);
    }

    @Override
    public synchronized Optional<DeletionJob> claim(final Duration timeout) {
        final Instant expired = now().minus(timeout);
        return entries.values().stream()
            .filter(entry -> entry.job().state() == State.PENDING
                    || entry.job().state() == State.RUNNING && !entry.updated().isAfter(expired))
            .map(Entry::job).findFirst()
            .map(job -> store(new DeletionJob(job.identifier(), job.target(), job.agent(), job.delegatedBy(),
                            job.clientIdentifier(), job.baseUrl(), State.RUNNING, job.checked(), job.deleted(),
                            job.error(), job.created(), job.finished(), Optional.of(randomUUID()))));
    }

    @Override
    public synchronized boolean recordProgress(final DeletionJob job, final long checked, final long deleted) {
        return update(job, State.RUNNING, checked, deleted, null);
    }

    @Override
    public synchronized boolean succeed(final DeletionJob job) {
        return finish(job, State.SUCCEEDED, null);
    }

    @Override
    public synchronized boolean fail(final DeletionJob job, final String error) {
        return finish(job, State.FAILED, error);
    }

    @Override
    public synchronized void removeFinished(final Instant before) {
        entries.values().removeIf(entry -> entry.job().finished().filter(before::isAfter).isPresent());
    }

    private boolean finish(final DeletionJob job, final State state, final String error) {
        return get(job.identifier())
            .filter(stored -> update(job, state, stored.checked(), stored.deleted(), error)).isPresent();
    }

    private boolean update(final DeletionJob job, final State state, final long checked, final long deleted,
            final String error) {
        return get(job.identifier())
            .filter(stored -> stored.state() == State.RUNNING && stored.claim().equals(job.claim()))
            .map(stored -> store(new DeletionJob(stored.identifier(), stored.target(), stored.agent(),
                            stored.delegatedBy(), stored.clientIdentifier(), stored.baseUrl(), state, checked, deleted,
                            Optional.ofNullable(error), stored.created(),
                            state == State.RUNNING ? Optional.empty() : Optional.of(now()),
                            stored.claim())))
            .isPresent();
    }

    private DeletionJob store(final DeletionJob job) {
        entries.put(job.identifier(), new Entry(job, now()));
        return job;
    }

    private record Entry(DeletionJob job, Instant updated) { }
}

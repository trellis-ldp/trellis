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

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_PURGE_BINARY_ON_DELETE;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Shutdown;
import jakarta.enterprise.event.Startup;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;

import org.apache.jena.graph.Node;
import org.eclipse.microprofile.config.Config;
import org.slf4j.Logger;
import org.trellisldp.api.AuthorizationService;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;

/**
 * Runs the jobs that delete a resource and everything that it contains, one job at a time.
 *
 * <p>A job first checks that the agent may delete every resource. If not, then it deletes nothing. After that, it
 * deletes the members of each container before the container, so that every remaining resource stays reachable.
 *
 * <p>If the server stops during a job, then another worker continues with whatever is left once the claim expires.
 */
@ApplicationScoped
public class DeletionWorker {

    /** The configuration key for how long the status of a finished job is available, 24 hours by default. */
    public static final String CONFIG_LWS_OPERATION_RETENTION = "trellis.lws.operation-retention";

    static final int BATCH_SIZE = 100;
    static final int MAX_ATTEMPTS = 10;

    private static final Logger LOGGER = getLogger(DeletionWorker.class);
    private static final Duration CLAIM_TIMEOUT = Duration.ofMinutes(5);
    private static final Duration DEFAULT_INTERVAL = Duration.ofSeconds(10);
    private static final Duration DEFAULT_RETENTION = Duration.ofHours(24);
    private static final int CLEANUP_FACTOR = 60;
    private static final long SHUTDOWN_SECONDS = 30;

    @Inject
    DeletionJobService jobService;

    @Inject
    ResourceService resourceService;

    @Inject
    BinaryService binaryService;

    @Inject
    AuthorizationService authorizationService;

    @Inject
    DeletionBatch batch;

    private final boolean purgeBinaries;
    private final Duration interval;
    private final Duration retention;
    private ScheduledExecutorService executor;
    private volatile boolean stopping;

    /**
     * Create the worker from the configuration.
     *
     * @throws IllegalArgumentException if the retention period is invalid
     */
    public DeletionWorker() {
        this(getConfig());
    }

    DeletionWorker(final Config config) {
        this(config.getOptionalValue(CONFIG_HTTP_PURGE_BINARY_ON_DELETE, Boolean.class).orElse(Boolean.FALSE),
                DEFAULT_INTERVAL,
                config.getOptionalValue(CONFIG_LWS_OPERATION_RETENTION, Duration.class).orElse(DEFAULT_RETENTION));
    }

    /**
     * Create the worker.
     *
     * @param purgeBinaries whether to remove the content of deleted binaries
     * @param interval how long to wait before looking for new jobs
     * @param retention how long to keep finished jobs
     */
    DeletionWorker(final boolean purgeBinaries, final Duration interval, final Duration retention) {
        if (!retention.isPositive()) {
            throw new IllegalArgumentException("Invalid value in " + CONFIG_LWS_OPERATION_RETENTION + ": " + retention);
        }
        this.purgeBinaries = purgeBinaries;
        this.interval = interval;
        this.retention = retention;
    }

    /**
     * Start to look for jobs.
     *
     * @param event the startup event
     */
    void onStartup(@Observes final Startup event) {
        executor = Executors.newSingleThreadScheduledExecutor(task -> {
            final Thread thread = new Thread(task, "trellis-deletion-worker");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(this::runJobs, interval.toMillis(), interval.toMillis(), MILLISECONDS);
        final long cleanup = interval.multipliedBy(CLEANUP_FACTOR).toMillis();
        executor.scheduleWithFixedDelay(this::removeFinishedJobs, interval.toMillis(), cleanup, MILLISECONDS);
    }

    /**
     * Look for jobs now, because there is a new one. This does not wait for the job.
     *
     * @param job the new job, which is stored by the time that this is called
     */
    void onCreated(@Observes(during = TransactionPhase.AFTER_SUCCESS) final DeletionJob job) {
        try {
            if (executor != null) {
                executor.execute(this::runJobs);
            }
        } catch (final RejectedExecutionException ex) {
            LOGGER.debug("The server is stopping. Another worker can run deletion job {} later", job.identifier(), ex);
        }
    }

    /**
     * Stop after the current transaction.
     *
     * @param event the shutdown event
     */
    void onShutdown(@Observes final Shutdown event) {
        stopping = true;
        if (executor != null) {
            // Don't interrupt the thread, because that would close the files of a local triplestore
            executor.shutdown();
            try {
                if (!executor.awaitTermination(SHUTDOWN_SECONDS, SECONDS)) {
                    LOGGER.warn("The current deletion job did not stop in time");
                }
            } catch (final InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Run every job that is available.
     */
    void runJobs() {
        try {
            Optional<DeletionJob> job = claim();
            while (job.isPresent()) {
                run(job.get());
                job = claim();
            }
        } catch (final RuntimeException ex) {
            // An exception would end the schedule. A job that is still claimed becomes available again later.
            LOGGER.error("Unable to run deletion jobs", ex);
        }
    }

    /**
     * Remove the jobs that finished longer ago than the retention period.
     */
    void removeFinishedJobs() {
        try {
            jobService.removeFinished(Instant.now().minus(retention));
        } catch (final RuntimeException ex) {
            // An exception would end the schedule
            LOGGER.error("Unable to remove finished deletion jobs", ex);
        }
    }

    private Optional<DeletionJob> claim() {
        return stopping ? Optional.empty() : jobService.claim(CLAIM_TIMEOUT);
    }

    private void run(final DeletionJob job) {
        LOGGER.info("Starting deletion job {}", job.identifier());
        try {
            final long checked = checkPermissions(job);
            deleteResources(job, checked);
            if (jobService.succeed(job)) {
                LOGGER.info("Finished deletion job {}", job.identifier());
            }
        } catch (final StoppedException ex) {
            LOGGER.info("Stopped during deletion job {}. Another worker can continue it later", job.identifier());
        } catch (final DeletionBatch.ClaimLostException ex) {
            LOGGER.warn("Another worker has taken over deletion job {}", job.identifier());
        } catch (final JobFailedException ex) {
            LOGGER.info("Deletion job {} failed: {}", job.identifier(), ex.getMessage());
            jobService.fail(job, ex.getMessage());
        } catch (final RuntimeException | StackOverflowError ex) {
            // Permission checks are recursive, and clients decide how deep the containers are
            LOGGER.error("Deletion job {} failed", job.identifier(), ex);
            jobService.fail(job, "An unexpected error occurred");
        }
    }

    private long checkPermissions(final DeletionJob job) {
        final Session session = batch.getInternalSession(job);
        final Subtree subtree = new Subtree(resourceService, job.target());
        // The resources that an earlier worker deleted had been checked, too
        long checked = job.deleted();
        while (subtree.hasNext()) {
            if (!authorizationService.canDelete(subtree.next(), session)) {
                throw notAllowed(job.deleted());
            }
            checked++;
            if (checked % BATCH_SIZE == 0) {
                recordProgress(job, checked);
            }
        }
        recordProgress(job, checked);
        return checked;
    }

    private void recordProgress(final DeletionJob job, final long checked) {
        checkStopping();
        if (!jobService.recordProgress(job, checked, job.deleted())) {
            throw new DeletionBatch.ClaimLostException();
        }
    }

    private void deleteResources(final DeletionJob job, final long checked) {
        final Map<Node, Integer> attempts = new HashMap<>();
        long deleted = job.deleted();
        Subtree subtree = new Subtree(resourceService, job.target());
        List<Node> identifiers = List.of();
        while (subtree.hasNext() || !identifiers.isEmpty()) {
            checkStopping();
            identifiers = fill(identifiers, subtree);
            Optional<Node> notEmpty;
            try {
                final DeletionBatch.Result result = batch.delete(job, identifiers, checked, deleted);
                deleted += result.deleted();
                purge(result.binaries());
                if (result.outcome() == DeletionBatch.Outcome.NOT_ALLOWED) {
                    throw notAllowed(deleted);
                }
                identifiers = identifiers.subList(result.processed(), identifiers.size());
                notEmpty = result.failed();
            } catch (final DeletionBatch.NotEmptyException ex) {
                notEmpty = Optional.of(ex.getContainer());
            }
            if (notEmpty.isPresent()) {
                if (attempts.merge(notEmpty.get(), 1, Integer::sum) >= MAX_ATTEMPTS) {
                    throw new JobFailedException("Other clients keep adding resources to a container");
                }
                // Start again with whatever is left
                subtree = new Subtree(resourceService, job.target());
                identifiers = List.of();
            }
        }
    }

    private static JobFailedException notAllowed(final long deleted) {
        return new JobFailedException("The agent may not delete every resource. "
                + (deleted == 0 ? "Nothing was deleted" : "Some resources were deleted"));
    }

    private static List<Node> fill(final List<Node> identifiers, final Subtree subtree) {
        final List<Node> filled = new ArrayList<>(identifiers);
        while (filled.size() < BATCH_SIZE && subtree.hasNext()) {
            filled.add(subtree.next());
        }
        return filled;
    }

    private void purge(final List<Node> binaries) {
        if (purgeBinaries) {
            for (final Node binary : binaries) {
                try {
                    binaryService.purgeContent(binary);
                } catch (final RuntimeException ex) {
                    // The resource no longer exists, so the job can continue
                    LOGGER.warn("Unable to remove the content of {}", binary, ex);
                }
            }
        }
    }

    private void checkStopping() {
        if (stopping) {
            throw new StoppedException();
        }
    }

    /** The server is stopping. */
    private static final class StoppedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** The job cannot be completed. */
    private static final class JobFailedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        JobFailedException(final String message) {
            super(message);
        }
    }
}

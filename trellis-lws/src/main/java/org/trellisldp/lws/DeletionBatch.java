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

import static java.time.Instant.now;
import static org.trellisldp.http.impl.HttpUtils.exists;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.jena.graph.Node;
import org.trellisldp.api.AuthorizationService;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.http.HttpSession;

/**
 * Deletes some of the resources of a {@link DeletionJob} in one transaction.
 */
@ApplicationScoped
class DeletionBatch {

    // A slow storage layer must not reach the timeout of the transaction, which is one minute by default
    private static final Duration MAX_DURATION = Duration.ofSeconds(20);

    @Inject
    ResourceService resourceService;

    @Inject
    DeletionJobService jobService;

    @Inject
    AuthorizationService authorizationService;

    @Inject
    ChangeRecorder recorder;

    /**
     * Delete resources, until one of them cannot be deleted. The resources before that one stay deleted.
     *
     * @param job the job
     * @param identifiers the resources, with the members of a container before the container
     * @param checked the number of resources that the job has checked
     * @param deleted the number of resources that the job has already deleted
     * @return the result
     * @throws ClaimLostException if another worker has the job. The transaction is rolled back
     * @throws NotEmptyException if a container got a new member during its deletion. The transaction is rolled back
     */
    @Transactional
    Result delete(final DeletionJob job, final List<Node> identifiers, final long checked, final long deleted) {
        // In a database, this also locks the job, so that no other worker can claim it during this transaction
        recordProgress(job, checked, deleted);

        final Session session = new HttpSession(job.agent(), job.delegatedBy().orElse(null),
                job.clientIdentifier().orElse(null));
        final Session internalSession = getInternalSession(job);
        final Instant end = now().plus(MAX_DURATION);
        final Set<Node> containers = new LinkedHashSet<>();
        final List<Node> binaries = new ArrayList<>();
        int processed = 0;
        int count = 0;
        Outcome outcome = Outcome.DELETED;
        for (final Node identifier : identifiers) {
            if (processed > 0 && now().isAfter(end)) {
                break;
            }
            final Resource resource = resourceService.get(identifier);
            // Another request may have deleted it
            if (exists(resource)) {
                outcome = check(identifier, internalSession);
                if (outcome != Outcome.DELETED) {
                    break;
                }
                delete(resource);
                recorder.deleted(session, job.baseUrl(), resource);
                resource.getBinaryMetadata().map(BinaryMetadata::getIdentifier).ifPresent(binaries::add);
                resource.getContainer().ifPresent(containers::add);
                containers.remove(identifier);
                count++;
                if (identifier.equals(job.target())) {
                    resource.getContainer().ifPresent(container -> updateParent(job, session, container));
                    resource.getContainer().ifPresent(containers::remove);
                }
            }
            processed++;
        }
        // The listing of a container that still exists has changed, so its entity tag has to change, too
        containers.forEach(resourceService::touch);
        recordProgress(job, checked, deleted + count);
        return new Result(outcome, processed, count, binaries,
                outcome == Outcome.DELETED ? Optional.empty() : Optional.of(identifiers.get(processed)));
    }

    /**
     * Get the session for permission checks, in which a user of this server has an internal identifier.
     *
     * @param job the job
     * @return the session
     */
    Session getInternalSession(final DeletionJob job) {
        return new HttpSession(resourceService.toInternal(job.agent(), job.baseUrl()),
                job.delegatedBy().map(user -> resourceService.toInternal(user, job.baseUrl())).orElse(null),
                job.clientIdentifier().orElse(null));
    }

    private Outcome check(final Node identifier, final Session session) {
        if (!authorizationService.canDelete(identifier, session)) {
            return Outcome.NOT_ALLOWED;
        }
        // Not every storage layer checks this
        return resourceService.getMembers(identifier, null, 1).isEmpty() ? Outcome.DELETED : Outcome.NOT_EMPTY;
    }

    private void delete(final Resource resource) {
        try {
            resourceService.delete(Metadata.builder(resource).build());
        } catch (final StorageConflictException ex) {
            // The storage layer may have changed the container already, so the transaction can't be committed
            throw new NotEmptyException(resource.getIdentifier(), ex);
        }
    }

    private void updateParent(final DeletionJob job, final Session session, final Node container) {
        resourceService.touch(container);
        recorder.membersChanged(session, job.baseUrl(), resourceService.get(container));
    }

    private void recordProgress(final DeletionJob job, final long checked, final long deleted) {
        if (!jobService.recordProgress(job, checked, deleted)) {
            throw new ClaimLostException();
        }
    }

    /** What happened to the resources. */
    enum Outcome {
        /** Every processed resource was deleted. */
        DELETED,
        /** The agent may not delete a resource. */
        NOT_ALLOWED,
        /** A container has members. */
        NOT_EMPTY
    }

    /**
     * The result of a transaction.
     *
     * @param outcome what happened
     * @param processed the number of resources that no longer exist, from the start of the list
     * @param deleted how many of them this transaction deleted
     * @param binaries the identifiers of the binaries that belonged to the deleted resources
     * @param failed the resource that could not be deleted, if there is one
     */
    record Result(Outcome outcome, int processed, int deleted, List<Node> binaries, Optional<Node> failed) { }

    /** Another worker has the job. */
    static class ClaimLostException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** A container got a new member during its deletion. */
    static class NotEmptyException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final transient Node container;

        NotEmptyException(final Node container, final Throwable cause) {
            super(cause);
            this.container = container;
        }

        Node getContainer() {
            return container;
        }
    }
}

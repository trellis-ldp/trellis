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
package org.trellisldp.api;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.apache.jena.graph.Node;

/**
 * A service that stores the jobs that delete a resource and everything that it contains.
 *
 * <p>Several workers, possibly in different Trellis instances, can use the same storage. A worker claims a job before
 * it runs it, and records its progress regularly. If it stops doing that, another worker can claim the job.
 */
public interface DeletionJobService {

    /**
     * Create a job, unless there is already an unfinished job for the same target.
     *
     * @param target the identifier of the resource to delete
     * @param agent the agent that requested the deletion
     * @param delegatedBy the user that delegated access to the agent, or {@code null} if there isn't one
     * @param clientIdentifier the identifier of the client application, or {@code null} if it isn't known
     * @param baseUrl the base URL of the server in the request, with a trailing slash
     * @return the new job, or the unfinished job for this target, which another agent may have requested
     */
    DeletionJob create(Node target, Node agent, Node delegatedBy, String clientIdentifier, String baseUrl);

    /**
     * Get a job.
     *
     * @param identifier the identifier of the job
     * @return the job, if it exists
     */
    Optional<DeletionJob> get(UUID identifier);

    /**
     * Claim the oldest job that is available. A job is available if it is pending, or if its worker has not recorded
     * any progress for some time.
     *
     * @param timeout how long a worker can go without recording progress before it loses its job
     * @return the job with its new claim, or an empty value if no job is available
     */
    Optional<DeletionJob> claim(Duration timeout);

    /**
     * Record the progress of a job, which also extends its claim.
     *
     * @param job the job, as it was claimed
     * @param checked the number of resources for which the agent's permission was checked
     * @param deleted the number of resources that were deleted
     * @return false if the job no longer has this claim, in which case the worker must stop
     */
    boolean recordProgress(DeletionJob job, long checked, long deleted);

    /**
     * Mark a job as succeeded.
     *
     * @param job the job, as it was claimed
     * @return false if the job no longer has this claim, in which case nothing is changed
     */
    boolean succeed(DeletionJob job);

    /**
     * Mark a job as failed.
     *
     * @param job the job, as it was claimed
     * @param error the reason for the failure
     * @return false if the job no longer has this claim, in which case nothing is changed
     */
    boolean fail(DeletionJob job, String error);

    /**
     * Remove the jobs that finished before a certain date.
     *
     * @param before the date
     */
    void removeFinished(Instant before);
}

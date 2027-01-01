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

import static java.util.Objects.requireNonNull;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.apache.jena.graph.Node;

/**
 * A background job that deletes a resource and everything that it contains.
 *
 * @param identifier the identifier of the job
 * @param target the identifier of the resource to delete
 * @param agent the agent that requested the deletion
 * @param delegatedBy the user that delegated access to the agent, if there is one
 * @param clientIdentifier the identifier of the client application that requested the deletion, if it is known
 * @param baseUrl the base URL of the server in the request, with a trailing slash
 * @param state the state of the job
 * @param checked the number of resources for which the job has checked the agent's permission
 * @param deleted the number of resources that the job has deleted
 * @param error the reason for the failure, if the job failed
 * @param created the date when the job was created
 * @param finished the date when the job succeeded or failed, if it has
 * @param claim identifies the claim of the worker that has the job, if one has claimed it
 */
public record DeletionJob(UUID identifier, Node target, Node agent, Optional<Node> delegatedBy,
        Optional<String> clientIdentifier, String baseUrl, State state, long checked, long deleted,
        Optional<String> error, Instant created, Optional<Instant> finished, Optional<UUID> claim) {

    /** The state of a job. */
    public enum State {
        /** No worker has claimed the job yet. */
        PENDING,
        /** A worker has claimed the job. */
        RUNNING,
        /** Every resource was deleted. */
        SUCCEEDED,
        /** The job stopped before every resource was deleted. */
        FAILED
    }

    /**
     * Create a deletion job.
     *
     * @throws NullPointerException if any value is null
     */
    public DeletionJob {
        requireNonNull(identifier, "Identifier may not be null!");
        requireNonNull(target, "Target may not be null!");
        requireNonNull(agent, "Agent may not be null!");
        requireNonNull(delegatedBy, "Delegating user may not be null!");
        requireNonNull(clientIdentifier, "Client identifier may not be null!");
        requireNonNull(baseUrl, "Base URL may not be null!");
        requireNonNull(state, "State may not be null!");
        requireNonNull(error, "Error may not be null!");
        requireNonNull(created, "Creation date may not be null!");
        requireNonNull(finished, "Finish date may not be null!");
        requireNonNull(claim, "Claim may not be null!");
    }
}

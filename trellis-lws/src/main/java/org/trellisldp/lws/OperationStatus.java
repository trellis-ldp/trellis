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

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_ABSENT;
import static java.util.Locale.ROOT;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.time.Instant;
import java.util.Optional;

import org.trellisldp.api.DeletionJob;

/**
 * The status of a recursive deletion, as clients see it.
 *
 * @param id the URL of the status
 * @param target the URL of the resource to delete
 * @param state the state: pending, running, succeeded or failed
 * @param checked the number of resources for which the agent's permission was checked
 * @param deleted the number of resources that were deleted
 * @param created the date of the request
 * @param finished the date when the deletion succeeded or failed, if it has
 * @param error the reason for the failure, if the deletion failed
 */
@JsonInclude(NON_ABSENT)
@JsonPropertyOrder({"id", "target", "state", "checked", "deleted", "created", "finished", "error"})
record OperationStatus(String id, String target, String state, long checked, long deleted, String created,
        Optional<String> finished, Optional<Problem> error) {

    /**
     * The details of a problem.
     *
     * @param type the type of the problem
     * @param detail the explanation of the problem
     * @see <a href="https://www.rfc-editor.org/rfc/rfc9457">RFC 9457</a>
     */
    @JsonPropertyOrder({"type", "detail"})
    record Problem(String type, String detail) {
    }

    /**
     * Describe the status of a job.
     *
     * @param job the job
     * @param url the URL of the status
     * @param target the URL of the resource to delete
     * @return the status
     */
    static OperationStatus from(final DeletionJob job, final String url, final String target) {
        return new OperationStatus(url, target, job.state().name().toLowerCase(ROOT), job.checked(), job.deleted(),
                job.created().toString(), job.finished().map(Instant::toString),
                job.error().map(error -> new Problem("about:blank", error)));
    }
}

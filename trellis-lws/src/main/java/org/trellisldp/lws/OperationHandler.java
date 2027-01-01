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

import static jakarta.ws.rs.HttpMethod.GET;
import static jakarta.ws.rs.HttpMethod.HEAD;
import static jakarta.ws.rs.HttpMethod.OPTIONS;
import static jakarta.ws.rs.core.HttpHeaders.ALLOW;
import static jakarta.ws.rs.core.HttpHeaders.CACHE_CONTROL;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE;
import static jakarta.ws.rs.core.Response.noContent;
import static jakarta.ws.rs.core.Response.ok;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotAcceptableException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;

import java.util.UUID;

import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.Session;
import org.trellisldp.vocabulary.Trellis;

/**
 * Builds the responses to requests for the status of a recursive deletion.
 *
 * <p>Access control lists do not apply to a status. Only the agent that requested the deletion and administrators can
 * read it. For anyone else, it does not exist.
 */
@ApplicationScoped
class OperationHandler {

    private static final String METHODS = String.join(",", GET, HEAD, OPTIONS);

    @Inject
    DeletionJobService jobService;

    /**
     * Check whether an agent may read the status of a job.
     *
     * @param job the job
     * @param session the session of the agent
     * @return true if the agent may read the status
     */
    static boolean canRead(final DeletionJob job, final Session session) {
        return Trellis.AdministratorAgent.equals(session.getAgent()) || job.agent().equals(session.getAgent());
    }

    /**
     * Build the response to a GET or HEAD request.
     *
     * @param context the request
     * @return the response
     */
    Response get(final RequestContext context) {
        final DeletionJob job = findJob(context);
        if (context.request().getAcceptableMediaTypes().stream().noneMatch(APPLICATION_JSON_TYPE::isCompatible)) {
            throw new NotAcceptableException();
        }
        final ResponseBuilder builder = ok().type(APPLICATION_JSON_TYPE).header(ALLOW, METHODS)
            .header(CACHE_CONTROL, "no-store");
        if (HEAD.equals(context.request().getMethod())) {
            return builder.build();
        }
        return builder.entity(Json.write(OperationStatus.from(job, context.getResourceUrl(),
                        context.getUrl(job.target())))).build();
    }

    /**
     * Build the response to an OPTIONS request.
     *
     * @param context the request
     * @return the response
     */
    Response options(final RequestContext context) {
        findJob(context);
        return noContent().header(ALLOW, METHODS).build();
    }

    private DeletionJob findJob(final RequestContext context) {
        return jobService.get(UUID.fromString(context.path().value().orElseThrow()))
            .filter(job -> context.addressing().isInStorage(job.target(), context.path()))
            .filter(job -> canRead(job, context.getSession())).orElseThrow(NotFoundException::new);
    }
}

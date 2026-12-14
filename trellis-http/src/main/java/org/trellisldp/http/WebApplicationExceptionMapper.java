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
package org.trellisldp.http;

import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.trellisldp.http.impl.ConstraintViolationException;

/**
 * Return the response of a {@link WebApplicationException}.
 *
 * <p>For a constraint violation, the response includes an RDF description of the violated constraints.
 *
 * <p>This mapper has a lower precedence than the default for user-supplied providers, so that an application can
 * replace it with its own mapper, for instance one that renders errors as RFC 9457 problem details.
 */
@Provider
@Priority(Priorities.USER + 1000)
public class WebApplicationExceptionMapper implements ExceptionMapper<WebApplicationException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(WebApplicationExceptionMapper.class);

    @Override
    public Response toResponse(final WebApplicationException err) {
        LOGGER.debug("Unhandled web application exception", err);

        if (err instanceof ConstraintViolationException violation) {
            return violation.getResponseWithViolations();
        }
        return err.getResponse();
    }
}

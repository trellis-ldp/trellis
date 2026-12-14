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
package org.trellisldp.quarkus;

import static jakarta.ws.rs.core.HttpHeaders.CONTENT_LENGTH;
import static jakarta.ws.rs.core.HttpHeaders.CONTENT_TYPE;

import io.quarkiverse.httpproblem.jaxrs.WebApplicationExceptionMapper;

import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.util.List;
import java.util.Map;

/**
 * Render a {@link WebApplicationException} as problem details, keeping every value of its headers.
 *
 * <p>The problem details extension keeps only one value of each header, but an LDP error can have several
 * {@code Link} headers, such as one for each violated constraint, and several {@code WWW-Authenticate}
 * challenges. This mapper delegates to the extension and then restores all of the values.
 */
@Provider
// The extension registers its mappers with a priority of 999; a lower value takes precedence
@Priority(900)
public class WebApplicationProblemMapper implements ExceptionMapper<WebApplicationException> {

    private final WebApplicationExceptionMapper delegate;

    /**
     * Create a mapper.
     *
     * @param delegate the mapper of the problem details extension
     */
    @Inject
    public WebApplicationProblemMapper(final WebApplicationExceptionMapper delegate) {
        this.delegate = delegate;
    }

    @Override
    public Response toResponse(final WebApplicationException err) {
        final Response problem = delegate.toResponse(err);
        final Response.ResponseBuilder builder = Response.fromResponse(problem);
        for (final Map.Entry<String, List<Object>> header : err.getResponse().getHeaders().entrySet()) {
            if (!CONTENT_LENGTH.equalsIgnoreCase(header.getKey()) && !CONTENT_TYPE.equalsIgnoreCase(header.getKey())
                    && header.getValue() != null && header.getValue().size() > 1) {
                builder.header(header.getKey(), null);
                header.getValue().forEach(value -> builder.header(header.getKey(), value));
            }
        }
        return builder.build();
    }
}

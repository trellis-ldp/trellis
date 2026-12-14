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
package org.trellisldp.http.impl;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

/**
 * An error for a request that violates one or more constraints.
 *
 * <p>The response of this exception carries the status and the {@code ldp:constrainedBy} links, but no entity:
 * per the JAX-RS specification, a {@link jakarta.ws.rs.WebApplicationException} with an entity bypasses any
 * {@link jakarta.ws.rs.ext.ExceptionMapper}. The RDF description of the violations is available separately,
 * with {@link #getResponseWithViolations()}, so that each application can decide how to render the error.
 */
public final class ConstraintViolationException extends ClientErrorException {

    private static final long serialVersionUID = 1L;

    private final transient StreamingOutput violations;
    private final transient MediaType mediaType;

    /**
     * Create a constraint violation error.
     *
     * @param message a description of the violated constraints
     * @param response the response, without an entity
     * @param violations the RDF description of the violations
     * @param mediaType the media type of the RDF description
     */
    public ConstraintViolationException(final String message, final Response response,
            final StreamingOutput violations, final MediaType mediaType) {
        super(message, response);
        this.violations = violations;
        this.mediaType = mediaType;
    }

    /**
     * Get the response of this error, with the RDF description of the violations as its entity.
     *
     * @return the response
     */
    public Response getResponseWithViolations() {
        return Response.fromResponse(getResponse()).entity(violations).type(mediaType).build();
    }
}

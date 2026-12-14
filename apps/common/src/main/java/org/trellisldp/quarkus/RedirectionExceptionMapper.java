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

import jakarta.ws.rs.RedirectionException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Return the response of a {@link RedirectionException} as it is.
 *
 * <p>Errors are rendered as problem details, but a redirection, such as a {@code 304 Not Modified} response, is not
 * an error: it keeps its own headers and has no body.
 */
@Provider
public class RedirectionExceptionMapper implements ExceptionMapper<RedirectionException> {

    @Override
    public Response toResponse(final RedirectionException err) {
        return err.getResponse();
    }
}

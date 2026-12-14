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

import static io.quarkus.vertx.http.runtime.RouteConstants.ROUTE_ORDER_UPLOAD_LIMIT;

import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.quarkus.runtime.configuration.MemorySize;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import java.util.Optional;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Render errors that the HTTP layer produces, outside of JAX-RS, as RFC 9457 problem details.
 *
 * <p>This covers a request body that is larger than {@code quarkus.http.limits.max-body-size}, when the request
 * declares its length, and requests that the HTTP layer rejects with a status code, such as a path that cannot be
 * decoded. A failure with an exception, such as an authentication failure, is left to Quarkus.
 */
@ApplicationScoped
public class HttpProblemRoutes {

    static final String APPLICATION_PROBLEM_JSON = "application/problem+json";

    private final ObjectMapper mapper;
    private final Optional<MemorySize> maxBodySize;

    /**
     * Create the problem details routes.
     *
     * @param mapper the JSON object mapper
     * @param maxBodySize the maximum size of a request body
     */
    @Inject
    public HttpProblemRoutes(final ObjectMapper mapper,
            @ConfigProperty(name = "quarkus.http.limits.max-body-size") final Optional<MemorySize> maxBodySize) {
        this.mapper = mapper;
        this.maxBodySize = maxBodySize;
    }

    void register(@Observes final Router router) {
        // Run just before the Quarkus handler that rejects a request body that is too large
        maxBodySize.map(MemorySize::asLongValue).ifPresent(limit ->
                router.route().order(ROUTE_ORDER_UPLOAD_LIMIT - 1).handler(ctx -> checkBodySize(ctx, limit)));
        router.route().failureHandler(this::handleFailure);
    }

    void checkBodySize(final RoutingContext ctx, final long limit) {
        final String length = ctx.request().getHeader(HttpHeaderNames.CONTENT_LENGTH);
        if (length != null && exceeds(length, limit)) {
            // The body is not read, so the connection cannot be reused
            ctx.response().putHeader(HttpHeaderNames.CONNECTION, "close");
            send(ctx, HttpResponseStatus.REQUEST_ENTITY_TOO_LARGE.code(),
                    "The request body is larger than the limit of " + limit + " bytes");
        } else {
            ctx.next();
        }
    }

    void handleFailure(final RoutingContext ctx) {
        if (ctx.failure() == null && ctx.statusCode() >= 400 && !ctx.response().headWritten()) {
            send(ctx, ctx.statusCode(), null);
        } else {
            ctx.next();
        }
    }

    private void send(final RoutingContext ctx, final int status, final String detail) {
        final ObjectNode problem = mapper.createObjectNode()
            .put("status", status)
            .put("title", HttpResponseStatus.valueOf(status).reasonPhrase());
        if (detail != null) {
            problem.put("detail", detail);
        }
        problem.put("instance", ctx.request().path());
        ctx.response().setStatusCode(status).putHeader(HttpHeaderNames.CONTENT_TYPE, APPLICATION_PROBLEM_JSON)
            .end(mapper.writeValueAsString(problem));
    }

    static boolean exceeds(final String length, final long limit) {
        try {
            return Long.parseLong(length.trim()) > limit;
        } catch (final NumberFormatException ex) {
            return false;
        }
    }
}

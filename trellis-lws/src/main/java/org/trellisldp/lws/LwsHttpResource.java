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

import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_JSONLD_PROFILE;

import io.micrometer.core.annotation.Timed;

import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.trellisldp.http.LdpResource;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.TrellisRequest;

/**
 * The HTTP operations of the LWS protocol.
 */
@ApplicationScoped
@Path("{path: .*}")
@LdpResource
@PermitAll
public class LwsHttpResource {

    private static final String SLASH = "/";

    /** The schema of a resource in the API description. */
    @Schema(name = "LinkedWebStorageResource", description = "A Linked Web Storage resource")
    public static class LinkedWebStorageResource {
    }

    @Inject
    ServiceBundler services;

    @Inject
    LwsAddressing addressing;

    @Context
    Request request;

    @Context
    UriInfo uriInfo;

    @Context
    HttpHeaders headers;

    private final String baseUrl;
    private final String jsonLdProfile;

    /**
     * Create the HTTP resource from the configuration.
     */
    public LwsHttpResource() {
        final Config config = getConfig();
        this.baseUrl = config.getOptionalValue(CONFIG_HTTP_BASE_URL, String.class).orElse(null);
        this.jsonLdProfile = config.getOptionalValue(CONFIG_HTTP_JSONLD_PROFILE, String.class).orElse(null);
    }

    /**
     * Read a resource.
     *
     * @return the response
     */
    @GET
    @Timed
    @Operation(summary = "Get a resource")
    @APIResponse(
        responseCode = "200",
        description = "The resource",
        content = {
            @Content(mediaType = "*/*",
                     schema = @Schema(implementation = LinkedWebStorageResource.class)),
            @Content(mediaType = "text/turtle",
                     schema = @Schema(implementation = LinkedWebStorageResource.class)),
            @Content(mediaType = "application/ld+json",
                     schema = @Schema(implementation = LinkedWebStorageResource.class)),
            @Content(mediaType = "application/n-triples",
                     schema = @Schema(implementation = LinkedWebStorageResource.class))})
    public Response getResource() {
        return getHandler().get();
    }

    /**
     * Read the headers of a resource.
     *
     * @return the response
     */
    @HEAD
    @Timed
    @Operation(summary = "Get the headers of a resource")
    @APIResponse(
        responseCode = "200",
        description = "The resource",
        content = {})
    public Response getResourceHeaders() {
        return getHandler().get();
    }

    /**
     * Read the options of a resource.
     *
     * @return the response
     */
    @OPTIONS
    @Timed
    @Operation(summary = "Get the interaction options of a resource")
    @APIResponse(
        responseCode = "204",
        description = "The options of the resource",
        content = {})
    public Response options() {
        return getHandler().options();
    }

    private GetHandler getHandler() {
        final LwsPath path = addressing.parse(getEncodedPath()).orElseThrow(NotFoundException::new);
        final TrellisRequest req = new TrellisRequest(request, uriInfo, headers);
        final String base = baseUrl != null ? baseUrl : req.getBaseUrl();
        return new GetHandler(req, services, addressing, path, base.endsWith(SLASH) ? base : base + SLASH,
                jsonLdProfile);
    }

    /**
     * Get the request path as the client sent it. Each resource has exactly one URL, so a path that only matches
     * after decoding does not refer to a resource.
     */
    private String getEncodedPath() {
        final String basePath = uriInfo.getBaseUri().getRawPath();
        final String path = uriInfo.getRequestUri().getRawPath();
        return path.startsWith(basePath) ? SLASH + path.substring(basePath.length()) : path;
    }
}

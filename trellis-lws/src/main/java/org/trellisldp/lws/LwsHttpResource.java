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

import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_VERSIONING;

import io.micrometer.core.annotation.Timed;

import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.UriInfo;

import java.io.InputStream;
import java.util.function.Supplier;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.trellisldp.api.StorageConflictException;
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

    @Inject
    GetHandler getHandler;

    @Inject
    PostHandler postHandler;

    @Inject
    UpdateHandler updateHandler;

    @Inject
    DeleteHandler deleteHandler;

    @Inject
    OperationHandler operationHandler;

    @Context
    Request request;

    @Context
    UriInfo uriInfo;

    @Context
    HttpHeaders headers;

    @Context
    SecurityContext security;

    private final String baseUrl;
    private final boolean versioning;

    /**
     * Create the HTTP resource from the configuration.
     */
    public LwsHttpResource() {
        this.baseUrl = getConfig().getOptionalValue(CONFIG_HTTP_BASE_URL, String.class).orElse(null);
        // Versions are not part of the LWS protocol
        this.versioning = getConfig().getOptionalValue(CONFIG_HTTP_VERSIONING, Boolean.class).orElse(Boolean.FALSE);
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
            @Content(mediaType = "application/linkset+json",
                     schema = @Schema(implementation = LinkedWebStorageResource.class)),
            @Content(mediaType = "application/n-triples",
                     schema = @Schema(implementation = LinkedWebStorageResource.class))})
    public Response getResource() {
        return read();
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
        return read();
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
        final RequestContext context = getContext();
        return isOperation(context) ? operationHandler.options(context) : getHandler.options(context);
    }

    /**
     * Create a resource in a container.
     *
     * @param body the content of the new data resource, or an empty body for a container
     * @return the response
     */
    @POST
    @Transactional
    @Timed
    @Operation(summary = "Create a resource in a container")
    @APIResponse(
        responseCode = "201",
        description = "The resource was created",
        content = {})
    public Response createResource(
            @RequestBody(description = "The content of the new data resource. A container has no content",
                         content = @Content(mediaType = "*/*",
                                            schema = @Schema(implementation = LinkedWebStorageResource.class)))
            final InputStream body) {
        return write(() -> postHandler.create(getContext(), body));
    }

    /**
     * Replace the content of a resource.
     *
     * @param body the new content of the resource
     * @return the response
     */
    @PUT
    @Transactional
    @Timed
    @Operation(summary = "Replace the content of a resource")
    @APIResponse(
        responseCode = "204",
        description = "The resource was changed",
        content = {})
    public Response replaceResource(
            @RequestBody(description = "The new content of the resource",
                         content = @Content(mediaType = "*/*",
                                            schema = @Schema(implementation = LinkedWebStorageResource.class)))
            final InputStream body) {
        return write(() -> updateHandler.replace(getContext(), body));
    }

    /**
     * Update the description or the links of a resource.
     *
     * @param body the update command
     * @return the response
     */
    @PATCH
    @Transactional
    @Timed
    @Operation(summary = "Update the description or the links of a resource")
    @APIResponse(
        responseCode = "204",
        description = "The resource was changed",
        content = {})
    public Response updateResource(
            @RequestBody(description = "The update command for a description, or the JSON Patch for a linkset",
                         content = {
                             @Content(mediaType = "application/sparql-update",
                                      schema = @Schema(implementation = LinkedWebStorageResource.class)),
                             @Content(mediaType = "application/json-patch+json",
                                      schema = @Schema(implementation = LinkedWebStorageResource.class))})
            final InputStream body) {
        return write(() -> updateHandler.patch(getContext(), body));
    }

    /**
     * Delete a resource.
     *
     * @return the response
     */
    @DELETE
    @Transactional
    @Timed
    @Operation(summary = "Delete a resource")
    @APIResponse(
        responseCode = "204",
        description = "The resource was deleted",
        content = {})
    @APIResponse(
        responseCode = "202",
        description = "The resource and everything that it contains will be deleted. The Location header has the URL "
            + "of the status of the deletion",
        content = {})
    public Response deleteResource() {
        return write(() -> deleteHandler.delete(getContext()));
    }

    private Response read() {
        final RequestContext context = getContext();
        return isOperation(context) ? operationHandler.get(context) : getHandler.get(context);
    }

    private static boolean isOperation(final RequestContext context) {
        return context.path().type() == LwsPath.Type.OPERATION;
    }

    private static Response write(final Supplier<Response> action) {
        try {
            return action.get();
        } catch (final StorageConflictException ex) {
            throw new ClientErrorException("The resource conflicts with another request", CONFLICT, ex);
        }
    }

    private RequestContext getContext() {
        final LwsPath path = addressing.parse(uriInfo).orElseThrow(NotFoundException::new);
        final TrellisRequest req = new TrellisRequest(request, uriInfo, headers, security);
        final String base = baseUrl != null ? baseUrl : req.getBaseUrl();
        return new RequestContext(req, services, addressing, path, base.endsWith(SLASH) ? base : base + SLASH,
                versioning);
    }
}

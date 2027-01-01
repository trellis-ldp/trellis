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

import static jakarta.ws.rs.HttpMethod.DELETE;
import static jakarta.ws.rs.core.HttpHeaders.IF_MATCH;
import static jakarta.ws.rs.core.HttpHeaders.IF_NONE_MATCH;
import static jakarta.ws.rs.core.HttpHeaders.IF_UNMODIFIED_SINCE;
import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static jakarta.ws.rs.core.Response.accepted;
import static jakarta.ws.rs.core.Response.noContent;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_PURGE_BINARY_ON_DELETE;
import static org.trellisldp.http.impl.HttpUtils.checkConditions;
import static org.trellisldp.http.impl.HttpUtils.isContainer;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;

import java.net.URI;
import java.util.List;
import java.util.Set;

import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.vocabulary.LDP;

/**
 * Deletes a resource.
 */
@ApplicationScoped
class DeleteHandler {

    private static final String DEPTH = "Depth";
    private static final String INFINITY = "infinity";
    private static final Set<String> CONDITIONS = Set.of(IF_MATCH, IF_NONE_MATCH, IF_UNMODIFIED_SINCE);

    @Inject
    ResourceService resourceService;

    @Inject
    BinaryService binaryService;

    @Inject
    ChangeRecorder recorder;

    @Inject
    ListingReader listings;

    @Inject
    DeletionJobService jobService;

    @Inject
    Event<DeletionJob> jobEvents;

    private final boolean purgeBinaries;

    /**
     * Create the handler from the configuration.
     */
    DeleteHandler() {
        this(getConfig().getOptionalValue(CONFIG_HTTP_PURGE_BINARY_ON_DELETE, Boolean.class).orElse(Boolean.FALSE));
    }

    /**
     * Create the handler.
     *
     * @param purgeBinaries whether to remove the content of a deleted binary
     */
    DeleteHandler(final boolean purgeBinaries) {
        this.purgeBinaries = purgeBinaries;
    }

    /**
     * Delete the resource, or start to delete it together with everything that it contains.
     *
     * @param context the request
     * @return the response
     */
    Response delete(final RequestContext context) {
        final Resource resource = context.findResource();
        context.checkMethod(resource, DELETE);
        if (isRecursive(context)) {
            return deleteRecursively(context, resource);
        }
        checkConditions(context.request(), RequestContext.getEntityTag(resource), resource.getModified());
        // Not every storage layer checks this
        if (RequestContext.hasTriples(resource, LDP.PreferContainment)) {
            throw new ClientErrorException("The container is not empty", CONFLICT);
        }

        resourceService.delete(Metadata.builder(resource).build());
        recorder.deleted(context, resource);
        resource.getContainer().ifPresent(container -> {
            resourceService.touch(container);
            recorder.membersChanged(context, resourceService.get(container));
        });
        // Do this last, so that a failed deletion does not leave a resource without its content
        if (purgeBinaries) {
            resource.getBinaryMetadata().map(BinaryMetadata::getIdentifier)
                .ifPresent(binaryService::purgeContent);
        }
        return noContent().build();
    }

    private Response deleteRecursively(final RequestContext context, final Resource resource) {
        checkRecursiveConditions(context, resource);
        final Session session = context.getSession();
        // If there already is an unfinished job for this resource, then this is that job
        final DeletionJob job = jobService.create(context.getIdentifier(), session.getAgent(),
                session.getDelegatedBy().orElse(null), session.getClientIdentifier().orElse(null), context.baseUrl());
        if (!OperationHandler.canRead(job, session)) {
            throw new ClientErrorException("Another agent is already deleting this resource", CONFLICT);
        }
        jobEvents.fire(job);
        return accepted().location(URI.create(context.addressing()
                    .getOperationUrl(context.getStorageUrl(), job.identifier()))).build();
    }

    /**
     * Check the conditional headers of a recursive deletion.
     *
     * <p>A container that has members has two entity tags: its own, and the one of its listing, which is what a client
     * gets from a GET request. Both are accepted here.
     */
    private void checkRecursiveConditions(final RequestContext context, final Resource resource) {
        final MultivaluedMap<String, String> headers = context.request().getHeaders();
        final EntityTag etag = RequestContext.getEntityTag(resource);
        if (!isContainer(resource.getInteractionModel()) || CONDITIONS.stream().noneMatch(headers::containsKey)) {
            checkConditions(context.request(), etag, resource.getModified());
            return;
        }
        final ListingReader.Listing listing = listings.read(context, resource, etag);
        final String ifMatch = headers.getFirst(IF_MATCH);
        final boolean own = ifMatch != null && ifMatch.contains(etag.getValue());
        checkConditions(context.request(), own ? etag : listing.etag(), listing.modified());
    }

    private static boolean isRecursive(final RequestContext context) {
        final List<String> values = context.request().getHeaders().getOrDefault(DEPTH, List.of());
        if (values.isEmpty()) {
            return false;
        }
        final String depth = String.join(",", values).strip();
        if (INFINITY.equalsIgnoreCase(depth)) {
            return true;
        } else if (!"0".equals(depth)) {
            throw new BadRequestException("The Depth header must be 0 or infinity");
        }
        return false;
    }
}

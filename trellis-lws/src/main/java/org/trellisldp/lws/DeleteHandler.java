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
import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static jakarta.ws.rs.core.Response.noContent;
import static org.trellisldp.http.impl.HttpUtils.checkConditions;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.LDP;

/**
 * Deletes a resource.
 */
final class DeleteHandler {

    private final RequestContext context;
    private final boolean purgeBinaries;

    /**
     * Create a handler for one request.
     *
     * @param context the request
     * @param purgeBinaries whether to remove the content of a deleted binary
     */
    DeleteHandler(final RequestContext context, final boolean purgeBinaries) {
        this.context = context;
        this.purgeBinaries = purgeBinaries;
    }

    /**
     * Delete the resource.
     *
     * @return the response
     */
    Response delete() {
        final Resource resource = context.findResource();
        context.checkMethod(resource, DELETE);
        checkConditions(context.request(), RequestContext.getEntityTag(resource), resource.getModified());
        // Not every storage layer checks this
        if (RequestContext.hasTriples(resource, LDP.PreferContainment)) {
            throw new ClientErrorException("The container is not empty", CONFLICT);
        }

        final ResourceService service = context.services().getResourceService();
        service.delete(Metadata.builder(resource).build());
        final ChangeRecorder recorder = new ChangeRecorder(context);
        recorder.deleted(resource);
        resource.getContainer().ifPresent(container -> {
            service.touch(container);
            recorder.membersChanged(service.get(container));
        });
        // Do this last, so that a failed deletion does not leave a resource without its content
        if (purgeBinaries) {
            resource.getBinaryMetadata().map(BinaryMetadata::getIdentifier)
                .ifPresent(context.services().getBinaryService()::purgeContent);
        }
        return noContent().build();
    }
}

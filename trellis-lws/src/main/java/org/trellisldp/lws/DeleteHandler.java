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
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_PURGE_BINARY_ON_DELETE;
import static org.trellisldp.http.impl.HttpUtils.checkConditions;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.LDP;

/**
 * Deletes a resource.
 */
@ApplicationScoped
class DeleteHandler {

    @Inject
    ResourceService resourceService;

    @Inject
    BinaryService binaryService;

    @Inject
    ChangeRecorder recorder;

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
     * Delete the resource.
     *
     * @param context the request
     * @return the response
     */
    Response delete(final RequestContext context) {
        final Resource resource = context.findResource();
        context.checkMethod(resource, DELETE);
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
}

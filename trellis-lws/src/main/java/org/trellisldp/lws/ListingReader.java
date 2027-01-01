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

import static java.nio.charset.StandardCharsets.UTF_8;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.EntityTag;

import java.time.Instant;

import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;

/**
 * Reads the listing of a container together with the values that conditional requests use.
 */
@ApplicationScoped
class ListingReader {

    /**
     * A listing.
     *
     * @param page the members on the requested page
     * @param content the content of the listing
     * @param json the content as JSON
     * @param etag the entity tag of the listing
     * @param modified the time when the listing last changed
     */
    record Listing(ContainerPages.Page page, ContainerListing content, byte[] json, EntityTag etag,
            Instant modified) {
    }

    @Inject
    ResourceService resourceService;

    @Inject
    ContainerPages pages;

    @Inject
    ExposedProperties exposedProperties;

    /**
     * Read the requested page of the listing, or the first one if the request is for the container.
     *
     * @param context the request
     * @param container the container
     * @param etag the entity tag of the container or of the page, which does not depend on the members
     * @return the listing
     */
    Listing read(final RequestContext context, final Resource container, final EntityTag etag) {
        final ContainerPages.Page page = pages.read(context.getIdentifier(), context.getPageCursor());
        final ContainerListing content = ContainerListing.from(context.getResourceUrl(),
                resourceService.countMembers(context.getIdentifier()), page.members(),
                exposedProperties.read(page.members(), context.baseUrl()), context::getUrl);
        final byte[] json = Json.write(content);
        // The members can change without the container. An empty container keeps its entity tag, for conditional DELETE
        final EntityTag tag = page.members().isEmpty() ? etag
            : RequestContext.getEntityTag(etag.getValue() + new String(json, UTF_8));
        return new Listing(page, content, json, tag, page.getModified(container.getModified()));
    }
}

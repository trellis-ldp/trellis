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

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Startup;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.apache.jena.graph.Node;
import org.eclipse.microprofile.config.Config;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.ResourceService;

/**
 * Reads the listing of a container, one page at a time.
 */
@ApplicationScoped
public class ContainerPages {

    /** The configuration key for the maximum number of members in one page of a container listing, 500 by default. */
    public static final String CONFIG_LWS_PAGE_SIZE = "trellis.lws.page-size";

    static final int DEFAULT_PAGE_SIZE = 500;

    /**
     * One page of a listing.
     *
     * @param members the members on this page
     * @param next the cursor of the next page, or empty if this is the last page
     */
    record Page(List<ContainerMember> members, Optional<UUID> next) {

        /**
         * Get the time when the content of this page last changed.
         *
         * @param container the modification date of the container
         * @return the latest modification date of the container and the members on this page
         */
        Instant getModified(final Instant container) {
            return members.stream().map(ContainerMember::modified).filter(container::isBefore)
                .max(Instant::compareTo).orElse(container);
        }
    }

    @Inject
    ResourceService resourceService;

    private final int pageSize;

    /**
     * Create the pages from the configuration.
     *
     * @throws IllegalArgumentException if the page size is invalid
     */
    public ContainerPages() {
        this(getConfig());
    }

    ContainerPages(final Config config) {
        this(config.getOptionalValue(CONFIG_LWS_PAGE_SIZE, Integer.class).orElse(DEFAULT_PAGE_SIZE));
    }

    ContainerPages(final int pageSize) {
        // Reading a page asks for one more member than it holds
        if (pageSize < 1 || pageSize == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid value in " + CONFIG_LWS_PAGE_SIZE + ": " + pageSize);
        }
        this.pageSize = pageSize;
    }

    /**
     * Create this bean at startup, so that an invalid setting stops the application.
     *
     * @param event the startup event
     */
    void onStartup(@Observes final Startup event) {
        // The constructor checks the configuration
    }

    /**
     * Read a page.
     *
     * @param container the identifier of the container
     * @param after the identifier of the last member of the previous page, or null for the first page
     * @return the page
     */
    Page read(final Node container, final Node after) {
        final List<ContainerMember> members = resourceService.getMembers(container, after, pageSize + 1);
        if (members.size() <= pageSize) {
            return new Page(members, Optional.empty());
        }
        final List<ContainerMember> page = members.subList(0, pageSize);
        return new Page(page, Optional.of(getCursor(page.get(pageSize - 1).identifier())));
    }

    /**
     * Get the UUID at the end of an identifier. Every member of a container has one.
     */
    private static UUID getCursor(final Node member) {
        final String uri = member.getURI();
        return UUID.fromString(uri.substring(uri.lastIndexOf('/') + 1));
    }
}

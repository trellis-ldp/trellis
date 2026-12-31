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

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MediaType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.trellisldp.api.Resource;

/**
 * The links of a resource, in the JSON form of a linkset.
 *
 * <p>The server manages all of these links. They are not stored, but come from the current state of the resource. The
 * Link headers of the resource have the same links.
 *
 * @param linkset the links, grouped by the resource that they describe
 * @see <a href="https://www.rfc-editor.org/rfc/rfc9264">RFC 9264: Linkset</a>
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-core/#linkset-resource">Linkset Resource</a>
 */
record Linkset(List<LinkContext> linkset) {

    static final MediaType MEDIA_TYPE = new MediaType("application", "linkset+json");
    static final String STORAGE = "https://www.w3.org/ns/lws#storage";

    private static final String DESCRIBED_BY = "describedby";
    private static final String LINKSET = "linkset";
    private static final String UP = "up";

    /**
     * The links that describe one resource.
     *
     * @param anchor the URL of the resource
     * @param relations the targets of the links for each relation type
     */
    @JsonPropertyOrder("anchor")
    record LinkContext(String anchor, @JsonAnyGetter Map<String, List<Target>> relations) {
    }

    /**
     * The target of a link.
     *
     * @param href the URL of the target
     * @param type the media type of the target, or null if it is not known
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"href", "type"})
    record Target(String href, String type) {

        static Target of(final String href) {
            return new Target(href, null);
        }
    }

    /**
     * Create the linkset of a container or a data resource.
     *
     * @param context the request
     * @param resource the resource
     * @return the linkset
     */
    static Linkset from(final RequestContext context, final Resource resource) {
        final String url = context.getResourceUrl();
        final Map<String, List<Target>> relations = new LinkedHashMap<>();
        relations.put(LINKSET, List.of(new Target(context.addressing().getLinksetUrl(url), MEDIA_TYPE.toString())));
        relations.put(DESCRIBED_BY, List.of(Target.of(context.addressing().getDescriptionUrl(url))));
        relations.put(STORAGE, List.of(Target.of(context.getStorageUrl())));
        relations.put(Link.TYPE, ResourceTypes.getTypes(resource.getInteractionModel()).map(Target::of).toList());
        // The root container has no parent
        resource.getContainer().ifPresent(parent -> relations.put(UP, List.of(Target.of(context.getUrl(parent)))));
        return new Linkset(List.of(new LinkContext(url, relations)));
    }

    /**
     * Get the links for the Link headers of the resource.
     *
     * @return the links
     */
    Stream<Link> links() {
        return linkset.stream().flatMap(context -> context.relations().entrySet().stream())
            .flatMap(relation -> relation.getValue().stream().map(target -> toLink(relation.getKey(), target)));
    }

    private static Link toLink(final String relation, final Target target) {
        final Link.Builder builder = Link.fromUri(target.href()).rel(relation);
        return target.type() == null ? builder.build() : builder.type(target.type()).build();
    }
}

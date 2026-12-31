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
import static jakarta.ws.rs.core.Response.status;
import static org.trellisldp.http.HttpConstants.MEMENTO;
import static org.trellisldp.http.HttpConstants.ORIGINAL;
import static org.trellisldp.http.HttpConstants.TIMEGATE;
import static org.trellisldp.http.HttpConstants.TIMEMAP;
import static org.trellisldp.http.impl.HttpUtils.isContainer;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MediaType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.trellisldp.api.Linkset;
import org.trellisldp.api.Linkset.LinkContext;
import org.trellisldp.api.Linkset.Target;
import org.trellisldp.api.Resource;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * The links of a container or a data resource.
 *
 * <p>The server manages some of these links. They are not stored, but come from the current state of the resource.
 * Clients manage all other links, and only those are stored. The relation type of a link determines who manages it.
 *
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-core/#linkset-resource">Linkset Resource</a>
 */
final class ResourceLinks {

    static final MediaType MEDIA_TYPE = new MediaType("application", "linkset+json");
    static final String STORAGE = "https://www.w3.org/ns/lws#storage";
    static final String FIRST = "first";
    static final String NEXT = "next";

    private static final String DESCRIBED_BY = "describedby";
    private static final String LINKSET = "linkset";
    private static final String UP = "up";

    // The links to versions and pages are only in the Link headers, but clients cannot add their own
    private static final Set<String> SERVER_MANAGED = Set.of(LINKSET, DESCRIBED_BY, STORAGE, UP, ORIGINAL, TIMEGATE,
            TIMEMAP, MEMENTO);
    private static final Set<String> PAGES = Set.of(FIRST, NEXT);

    /**
     * Get all links of a resource.
     *
     * @param context the request
     * @param resource the resource
     * @return the links. The links of the resource itself are first
     */
    static Linkset get(final RequestContext context, final Resource resource) {
        final String url = context.getResourceUrl();
        final Map<String, List<Target>> relations = getServerLinks(context, resource);
        final List<LinkContext> others = new ArrayList<>();
        resource.getLinkset().map(stored -> mapUrls(stored, context::toExternal)).map(Linkset::linkset)
            .orElseGet(List::of).forEach(links -> {
                if (url.equals(links.anchor())) {
                    addAll(relations, links.relations());
                } else {
                    others.add(links);
                }
            });
        return new Linkset(Stream.concat(Stream.of(new LinkContext(url, relations)), others.stream()).toList());
    }

    /**
     * Get the links to store from a linkset that replaces all links of a resource.
     *
     * @param context the request
     * @param resource the resource
     * @param linkset the new linkset, with absolute URLs
     * @return the links that clients manage
     * @throws ClientErrorException if the linkset does not have the same server-managed links as the resource
     */
    static Linkset getClientLinks(final RequestContext context, final Resource resource, final Linkset linkset) {
        final String url = context.getResourceUrl();
        final Map<String, Map<String, List<Target>>> links = new LinkedHashMap<>();
        links.put(url, new LinkedHashMap<>());
        linkset.linkset().forEach(item ->
                addAll(links.computeIfAbsent(item.anchor(), anchor -> new LinkedHashMap<>()), item.relations()));

        final Map<String, List<Target>> serverLinks = getServerLinks(context, resource);
        links.forEach((anchor, relations) -> {
            final Map<String, List<Target>> expected = url.equals(anchor) ? serverLinks : Map.of();
            getReservedRelations(resource).forEach(relation -> {
                if (!Objects.equals(expected.get(relation), relations.remove(relation))) {
                    throw constraintViolation("The server manages the links with this relation type: " + relation,
                            Trellis.InvalidProperty);
                }
            });
        });
        final List<Target> types = getClientTypes(links.get(url).remove(Link.TYPE), serverLinks.get(Link.TYPE));
        addAll(links.get(url), Map.of(Link.TYPE, types));

        return new Linkset(links.entrySet().stream().filter(entry -> !entry.getValue().isEmpty())
                .map(entry -> new LinkContext(entry.getKey(), entry.getValue())).toList());
    }

    /**
     * Convert all URLs in a linkset.
     *
     * @param linkset the linkset
     * @param mapper the conversion
     * @return the converted linkset
     */
    static Linkset mapUrls(final Linkset linkset, final UnaryOperator<String> mapper) {
        return new Linkset(linkset.linkset().stream().map(links -> {
            final Map<String, List<Target>> relations = new LinkedHashMap<>();
            links.relations().forEach((relation, targets) -> relations.put(relation, targets.stream()
                        .map(target -> new Target(mapper.apply(target.href()), target.type(), target.title(),
                                target.localizedTitle(), target.hreflang(), target.media(), target.extensions()))
                        .toList()));
            return new LinkContext(mapper.apply(links.anchor()), relations);
        }).toList());
    }

    private static Map<String, List<Target>> getServerLinks(final RequestContext context, final Resource resource) {
        final String url = context.getResourceUrl();
        final Map<String, List<Target>> relations = new LinkedHashMap<>();
        relations.put(LINKSET, List.of(new Target(context.addressing().getLinksetUrl(url), MEDIA_TYPE.toString(), null,
                        List.of(), List.of(), null, Map.of())));
        relations.put(DESCRIBED_BY, List.of(Target.of(context.addressing().getDescriptionUrl(url))));
        relations.put(STORAGE, List.of(Target.of(context.getStorageUrl())));
        relations.put(Link.TYPE, ResourceTypes.getTypes(resource.getInteractionModel()).map(Target::of).toList());
        // The root container has no parent
        resource.getContainer().ifPresent(parent -> relations.put(UP, List.of(Target.of(context.getUrl(parent)))));
        return relations;
    }

    private static Set<String> getReservedRelations(final Resource resource) {
        final Set<String> relations = new TreeSet<>(SERVER_MANAGED);
        if (isContainer(resource.getInteractionModel())) {
            relations.addAll(PAGES);
        }
        return relations;
    }

    private static List<Target> getClientTypes(final List<Target> types, final List<Target> serverTypes) {
        if (types == null || !types.containsAll(serverTypes)) {
            throw constraintViolation("The linkset must have all of the types that the server gives to the resource",
                    Trellis.InvalidType);
        }
        final List<Target> clientTypes = types.stream().filter(type -> !serverTypes.contains(type)).toList();
        if (clientTypes.stream().map(Target::href).anyMatch(ResourceTypes::isReserved)) {
            throw constraintViolation("Clients cannot add LWS or LDP types to a resource", Trellis.InvalidType);
        }
        return clientTypes;
    }

    private static void addAll(final Map<String, List<Target>> relations, final Map<String, List<Target>> added) {
        added.forEach((relation, targets) -> {
            // A relation type without targets has no links
            if (!targets.isEmpty()) {
                relations.merge(relation, targets, (a, b) -> Stream.concat(a.stream(), b.stream()).toList());
            }
        });
    }

    private static ClientErrorException constraintViolation(final String message, final Node constraint) {
        return new ClientErrorException(message,
                status(CONFLICT).link(constraint.getURI(), LDP.constrainedBy.getURI()).build());
    }

    private ResourceLinks() {
        // Prevent instantiation
    }
}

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

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_ABSENT;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE;
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static org.trellisldp.http.impl.HttpUtils.isContainer;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import jakarta.ws.rs.core.MediaType;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.IOService;

/**
 * One page of a container listing, in the JSON form that LWS defines.
 *
 * <p>The document is JSON-LD, but its structure is always the same, so it is written directly as JSON.
 *
 * @param context the JSON-LD context
 * @param id the URL of the container
 * @param type the type of the container
 * @param totalItems the number of members on all of the pages
 * @param items the members on this page
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-core/#container-representation">Container Representation</a>
 */
@JsonPropertyOrder({"@context", "id", "type", "totalItems", "items"})
record ContainerListing(@JsonProperty("@context") String context, String id, String type, long totalItems,
        List<Item> items) {

    private static final MediaType JSON_LD = new MediaType("application", "ld+json",
            Map.of("profile", Json.LWS_CONTEXT));
    private static final String CONTAINER = "Container";

    // Every RDF resource is available as Turtle
    private static final List<Representation> RDF = List.of(new Representation("text/turtle", Optional.empty()));

    /**
     * A member of the container.
     *
     * @param id the URL of the member
     * @param type the type of the member
     * @param representations the available representations, or empty if the member is a container
     * @param modified the modification date
     */
    @JsonInclude(NON_ABSENT)
    @JsonPropertyOrder({"id", "type", "representations", "modified"})
    record Item(String id, String type, Optional<List<Representation>> representations, String modified) {

        static Item from(final ContainerMember member, final String url) {
            final String modified = member.modified().toString();
            if (isContainer(member.interactionModel())) {
                return new Item(url, CONTAINER, Optional.empty(), modified);
            }
            return new Item(url, "DataResource",
                    Optional.of(member.binary().map(Representation::from).map(List::of).orElse(RDF)), modified);
        }
    }

    /**
     * A representation of a member.
     *
     * @param format the media type
     * @param size the size in bytes, if it was recorded
     */
    @JsonInclude(NON_ABSENT)
    @JsonPropertyOrder({"format", "size"})
    record Representation(String format, Optional<Long> size) {

        static Representation from(final BinaryMetadata binary) {
            return new Representation(binary.getMimeType().orElse(APPLICATION_OCTET_STREAM), binary.getSize());
        }
    }

    /**
     * Create a listing.
     *
     * @param container the URL of the container
     * @param totalItems the number of members on all of the pages
     * @param members the members on this page
     * @param urls gets the URL of a member from its identifier
     * @return the listing
     */
    static ContainerListing from(final String container, final long totalItems, final List<ContainerMember> members,
            final Function<Node, String> urls) {
        return new ContainerListing(Json.LWS_CONTEXT, container, CONTAINER, totalItems, members.stream()
                .map(member -> Item.from(member, urls.apply(member.identifier()))).toList());
    }

    /**
     * Get the media type of the listing, if the client prefers JSON to the other RDF syntaxes.
     *
     * @param ioService the I/O service
     * @param acceptableTypes the types that the client accepts, in order of preference
     * @return the media type, or empty if the response should have another syntax. JSON-LD always has the LWS profile
     */
    static Optional<MediaType> getMediaType(final IOService ioService, final List<MediaType> acceptableTypes) {
        final List<MediaType> available = Stream.concat(
                ioService.supportedReadSyntaxes().stream().map(syntax -> MediaType.valueOf(syntax.getHeaderString())),
                Stream.of(APPLICATION_JSON_TYPE)).toList();
        return acceptableTypes.stream().flatMap(type -> available.stream().filter(type::isCompatible)).findFirst()
            .filter(type -> type.isCompatible(JSON_LD) || type.isCompatible(APPLICATION_JSON_TYPE))
            .map(type -> type.isCompatible(JSON_LD) ? JSON_LD : type);
    }
}

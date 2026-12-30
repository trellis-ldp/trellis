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

import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE;
import static org.trellisldp.http.impl.HttpUtils.isContainer;

import jakarta.ws.rs.core.MediaType;

import java.io.OutputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.IOService;

import tools.jackson.core.JsonGenerator;

/**
 * One page of a container listing, in the JSON form that LWS defines.
 *
 * <p>The document is JSON-LD, but its structure is always the same, so it is written directly as JSON.
 *
 * @param container the URL of the container
 * @param totalItems the number of members on all of the pages
 * @param page the members on this page
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-core/#container-representation">Container Representation</a>
 */
record ContainerListing(String container, long totalItems, ContainerPages.Page page) {

    private static final MediaType JSON_LD = new MediaType("application", "ld+json",
            Map.of("profile", Json.LWS_CONTEXT));

    // Every RDF resource is available as Turtle
    private static final String RDF_FORMAT = "text/turtle";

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

    /**
     * Get a value that is different whenever the content of the listing is different.
     *
     * @param revision the revision of the container
     * @return the revision of the listing. If there are no members, this is the revision of the container
     */
    String getRevision(final String revision) {
        if (page.members().isEmpty()) {
            return revision;
        }
        final StringBuilder builder = new StringBuilder(revision).append('\n').append(totalItems)
            .append('\n').append(page.next().isPresent());
        page.members().forEach(member -> builder.append('\n').append(member.identifier().getURI())
                .append(' ').append(member.modified()).append(' ').append(isContainer(member.interactionModel()))
                .append(' ').append(getFormat(member))
                .append(' ').append(member.binary().flatMap(BinaryMetadata::getSize).orElse(null)));
        return builder.toString();
    }

    /**
     * Get the time when the content of the listing last changed.
     *
     * @param modified the modification date of the container
     * @return the latest modification date of the container and the members on this page
     */
    Instant getModified(final Instant modified) {
        return Stream.concat(Stream.of(modified), page.members().stream().map(ContainerMember::modified))
            .max(Instant::compareTo).orElse(modified);
    }

    /**
     * Write the listing.
     *
     * @param output the output stream, which is not closed
     * @param urls gets the URL of a member from its identifier
     */
    void write(final OutputStream output, final Function<Node, String> urls) {
        try (final JsonGenerator json = Json.createGenerator(output)) {
            json.writeStartObject();
            json.writeStringProperty("@context", Json.LWS_CONTEXT);
            json.writeStringProperty("id", container);
            json.writeStringProperty("type", "Container");
            json.writeNumberProperty("totalItems", totalItems);
            json.writeArrayPropertyStart("items");
            page.members().forEach(member -> writeMember(json, member, urls.apply(member.identifier())));
            json.writeEndArray();
            json.writeEndObject();
        }
    }

    private static void writeMember(final JsonGenerator json, final ContainerMember member, final String url) {
        final boolean isContainer = isContainer(member.interactionModel());
        json.writeStartObject();
        json.writeStringProperty("id", url);
        json.writeStringProperty("type", isContainer ? "Container" : "DataResource");
        if (!isContainer) {
            json.writeArrayPropertyStart("representations");
            json.writeStartObject();
            json.writeStringProperty("format", getFormat(member));
            member.binary().flatMap(BinaryMetadata::getSize)
                .ifPresent(size -> json.writeNumberProperty("size", size.longValue()));
            json.writeEndObject();
            json.writeEndArray();
        }
        json.writeStringProperty("modified", member.modified().toString());
        json.writeEndObject();
    }

    private static String getFormat(final ContainerMember member) {
        return member.binary().map(binary -> binary.getMimeType().orElse(MediaType.APPLICATION_OCTET_STREAM))
            .orElse(RDF_FORMAT);
    }
}

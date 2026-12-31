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

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import jakarta.ws.rs.core.MediaType;

import java.util.List;

/**
 * The description of a storage.
 *
 * <p>The description is a W3C Controlled Identifier document. It is not stored: the server generates it for each
 * request.
 *
 * @param context the JSON-LD contexts
 * @param id the URL of the storage
 * @param type the type of the storage
 * @param service the services of the storage
 * @param capability the capabilities of the storage. If there are none, they are not in the document
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-core/#storage-description">Storage Description Resource</a>
 */
@JsonPropertyOrder({"@context", "id", "type", "service", "capability"})
record StorageDescription(@JsonProperty("@context") List<String> context, String id, String type,
        List<Service> service, @JsonInclude(NON_EMPTY) List<ExposedMetadata> capability) {

    /** The media types of the description, with the default one first. The content is the same for each of them. */
    static final List<MediaType> MEDIA_TYPES = List.of(new MediaType("application", "cid"),
            new MediaType("application", "ld+json"));

    private static final String CID_CONTEXT = "https://www.w3.org/ns/cid/v1";
    private static final String LWS_SPECIFICATION = "https://www.w3.org/TR/lws10-core/";

    /**
     * A service of the storage.
     *
     * @param type the type of the service
     * @param serviceEndpoint the URL of the service
     * @param conformsTo the specifications that the service implements
     */
    @JsonPropertyOrder({"type", "serviceEndpoint", "conformsTo"})
    record Service(String type, String serviceEndpoint, List<String> conformsTo) {
    }

    /**
     * The capability to include some properties of the members in a container listing.
     *
     * @param type the type of the capability
     * @param properties the IRIs of the properties
     */
    @JsonPropertyOrder({"type", "properties"})
    record ExposedMetadata(String type, List<String> properties) {
    }

    /**
     * Create a description.
     *
     * @param storageUrl the URL of the storage
     * @param rootUrl the URL of the root container of the storage
     * @param properties the IRIs of the properties of members that are in a container listing
     * @return the description
     */
    static StorageDescription from(final String storageUrl, final String rootUrl,
            final List<String> properties) {
        return new StorageDescription(List.of(CID_CONTEXT, Json.LWS_CONTEXT), storageUrl, "Storage",
                List.of(new Service("StorageRoot", rootUrl, List.of(LWS_SPECIFICATION))),
                properties.isEmpty() ? List.of() : List.of(new ExposedMetadata("ExposedMetadata", properties)));
    }
}

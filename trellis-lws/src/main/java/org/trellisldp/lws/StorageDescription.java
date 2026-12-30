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

import jakarta.json.Json;
import jakarta.ws.rs.core.MediaType;

import java.util.List;

/**
 * Writes the description of a storage.
 *
 * <p>The description is a W3C Controlled Identifier document. It is not stored: the server generates it for each
 * request.
 *
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-core/#storage-description">Storage Description Resource</a>
 */
final class StorageDescription {

    /** The media types of the description, with the default one first. The content is the same for each of them. */
    static final List<MediaType> MEDIA_TYPES = List.of(new MediaType("application", "cid"),
            new MediaType("application", "ld+json"));

    private static final String CID_CONTEXT = "https://www.w3.org/ns/cid/v1";
    private static final String LWS_CONTEXT = "https://www.w3.org/ns/lws/v1";
    private static final String LWS_SPECIFICATION = "https://www.w3.org/TR/lws10-core/";

    /**
     * Write the description.
     *
     * @param storageUrl the URL of the storage
     * @param rootUrl the URL of the root container of the storage
     * @return the JSON document
     */
    static byte[] write(final String storageUrl, final String rootUrl) {
        return Json.createObjectBuilder()
            .add("@context", Json.createArrayBuilder().add(CID_CONTEXT).add(LWS_CONTEXT))
            .add("id", storageUrl)
            .add("type", "Storage")
            .add("service", Json.createArrayBuilder().add(Json.createObjectBuilder()
                        .add("type", "StorageRoot")
                        .add("serviceEndpoint", rootUrl)
                        .add("conformsTo", Json.createArrayBuilder().add(LWS_SPECIFICATION))))
            .build().toString().getBytes(UTF_8);
    }

    private StorageDescription() {
        // Prevent instantiation
    }
}

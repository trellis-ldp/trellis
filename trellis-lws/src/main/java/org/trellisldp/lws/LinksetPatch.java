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

import static jakarta.json.stream.JsonCollectors.toJsonArray;
import static jakarta.ws.rs.core.Response.Status.CONFLICT;
import static jakarta.ws.rs.core.Response.Status.REQUEST_ENTITY_TOO_LARGE;

import jakarta.json.JsonArray;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import jakarta.json.JsonStructure;
import jakarta.json.JsonValue;
import jakarta.json.spi.JsonProvider;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.MediaType;

import java.io.StringReader;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A change of a linkset, as a JSON Patch document (RFC 6902).
 */
final class LinksetPatch {

    static final MediaType MEDIA_TYPE = new MediaType("application", "json-patch+json");

    static final int MAX_OPERATIONS = 1000;

    // The members that each operation must have, in addition to its path
    private static final Set<String> WITH_VALUE = Set.of("add", "replace", "test");
    private static final Set<String> WITH_SOURCE = Set.of("copy", "move");
    private static final String REMOVE = "remove";

    private final JsonProvider provider;
    private final List<JsonObject> operations;

    private LinksetPatch(final JsonProvider provider, final List<JsonObject> operations) {
        this.provider = provider;
        this.operations = operations;
    }

    /**
     * Read a patch.
     *
     * @param json the JSON document
     * @return the patch
     * @throws BadRequestException if the document is not a valid patch
     * @throws ClientErrorException if the patch has too many operations
     */
    static LinksetPatch read(final String json) {
        final JsonProvider provider = JsonProvider.provider();
        try {
            if (parse(provider, json) instanceof JsonArray patch
                    && patch.stream().allMatch(operation -> isValid(provider, operation))) {
                if (patch.size() > MAX_OPERATIONS) {
                    throw new ClientErrorException("The patch has too many operations", REQUEST_ENTITY_TOO_LARGE);
                }
                return new LinksetPatch(provider, patch.getValuesAs(JsonObject.class));
            }
        } catch (final JsonException ex) {
            throw invalid(ex);
        }
        throw invalid(null);
    }

    /**
     * Apply the patch.
     *
     * @param linkset the linkset, as JSON
     * @param maxLength the maximum length of the JSON document after each operation
     * @return the changed document, which may not be a valid linkset
     * @throws ClientErrorException if the patch does not apply to the linkset, or if the document becomes too large
     */
    String apply(final String linkset, final long maxLength) {
        String current = linkset;
        try {
            // A copy operation can double the size or the depth of the document, so a short patch can create a very
            // large one. The length is checked after each operation, and the parser limits the depth.
            for (final JsonObject operation : operations) {
                final JsonArray patch = Stream.of(operation).collect(toJsonArray());
                current = provider.createPatch(patch).apply(parse(provider, current)).toString();
                if (current.length() > maxLength) {
                    throw new ClientErrorException("The linkset is too large", REQUEST_ENTITY_TOO_LARGE);
                }
            }
        } catch (final JsonException ex) {
            throw new ClientErrorException("The patch does not apply to the linkset", CONFLICT, ex);
        }
        return current;
    }

    private static JsonStructure parse(final JsonProvider provider, final String json) {
        try (final JsonReader reader = provider.createReader(new StringReader(json))) {
            return reader.read();
        } catch (final JsonException ex) {
            throw ex;
        } catch (final RuntimeException ex) {
            // Parsson does not use a JsonException for a document that is too deeply nested
            throw new JsonException("Invalid JSON document", ex);
        }
    }

    /**
     * Check the structure of an operation. The JSON library only does this when it applies the operation, and it does
     * not report every error with a JsonException.
     */
    private static boolean isValid(final JsonProvider provider, final JsonValue value) {
        if (value instanceof JsonObject operation && operation.get("op") instanceof JsonString op
                && isPointer(provider, operation.get("path"))) {
            final String name = op.getString();
            return REMOVE.equals(name) || WITH_VALUE.contains(name) && operation.containsKey("value")
                || WITH_SOURCE.contains(name) && isPointer(provider, operation.get("from"));
        }
        return false;
    }

    private static boolean isPointer(final JsonProvider provider, final JsonValue value) {
        // This throws a JsonException if the pointer is not valid
        return value instanceof JsonString pointer && provider.createPointer(pointer.getString()) != null;
    }

    private static BadRequestException invalid(final JsonException cause) {
        return new BadRequestException("The request body is not a valid JSON Patch document", cause);
    }
}

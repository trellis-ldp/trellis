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
package org.trellisldp.jena;

import com.apicatalog.jsonld.uri.UriUtils;

import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import org.trellisldp.api.TrellisRuntimeException;

/**
 * Checks JSON-LD input for node identifiers and types that are not IRI references.
 *
 * <p>The Titanium JSON-LD processor used by Jena resolves an {@code @id} or {@code @type} value that cannot be
 * parsed as an IRI reference (for example, one containing a space) to the document's base IRI, rather than
 * reporting an error. That would silently produce incorrect triples, so such input is rejected before it is
 * parsed. The check uses the same IRI parsing as Titanium, so it only rejects values that Titanium would resolve
 * in this way.
 */
final class JsonLdInputValidator {

    private static final String CONTEXT = "@context";
    private static final String ID = "@id";
    private static final String TYPE = "@type";
    private static final String BLANK_NODE_PREFIX = "_:";
    private static final String KEYWORD_PREFIX = "@";

    /**
     * Validate a JSON-LD document.
     *
     * @param value the parsed JSON-LD document
     * @throws TrellisRuntimeException if an {@code @id} or {@code @type} value is not an IRI reference
     */
    static void validate(final JsonValue value) {
        switch (value.getValueType()) {
            case ARRAY:
                value.asJsonArray().forEach(JsonLdInputValidator::validate);
                break;
            case OBJECT:
                value.asJsonObject().forEach((key, member) -> {
                    if (ID.equals(key) || TYPE.equals(key)) {
                        validateIdentifiers(key, member);
                    } else if (!CONTEXT.equals(key)) {
                        // Contexts may legitimately use keywords and terms in these positions
                        validate(member);
                    }
                });
                break;
            default:
                break;
        }
    }

    private static void validateIdentifiers(final String key, final JsonValue value) {
        if (value.getValueType() == JsonValue.ValueType.STRING) {
            validateIdentifier(key, ((JsonString) value).getString());
        } else if (value.getValueType() == JsonValue.ValueType.ARRAY) {
            value.asJsonArray().stream().filter(JsonString.class::isInstance).map(JsonString.class::cast)
                .forEach(item -> validateIdentifier(key, item.getString()));
        }
    }

    private static void validateIdentifier(final String key, final String identifier) {
        final String value = identifier.strip();
        // The empty string refers to the document itself; blank nodes and keywords are not IRIs
        if (value.isEmpty() || value.startsWith(BLANK_NODE_PREFIX) || value.startsWith(KEYWORD_PREFIX)) {
            return;
        }
        if (UriUtils.create(value) == null) {
            throw new TrellisRuntimeException("Invalid " + key + " value in JSON-LD: " + value);
        }
    }

    private JsonLdInputValidator() {
        // prevent instantiation
    }
}

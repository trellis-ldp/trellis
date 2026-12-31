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
package org.trellisldp.api;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;
import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/**
 * A set of links, with the structure of {@code application/linkset+json}.
 *
 * @param linkset the links, grouped by their context
 *
 * @see <a href="https://www.rfc-editor.org/rfc/rfc9264.html">RFC 9264</a>
 */
public record Linkset(List<LinkContext> linkset) {

    // Anything that these records cannot represent is an error, so that no part of a document is lost
    private static final ObjectMapper MAPPER = JsonMapper.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .withCoercionConfig(LogicalType.Textual, config -> config
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
        .build();

    /**
     * Create a linkset.
     */
    public Linkset {
        linkset = List.copyOf(linkset);
    }

    /**
     * Read a linkset from JSON.
     *
     * @param json the JSON, in the structure of {@code application/linkset+json}
     * @return the linkset
     * @throws IllegalArgumentException if the value is not a valid linkset
     */
    public static Linkset fromJson(final String json) {
        try {
            return requireNonNull(MAPPER.readValue(json, Linkset.class), "A linkset cannot be null!");
        } catch (final JacksonException | NullPointerException ex) {
            throw new IllegalArgumentException("Invalid linkset: " + ex.getMessage(), ex);
        }
    }

    /**
     * Write this linkset as JSON.
     *
     * @return the JSON, in the structure of {@code application/linkset+json}
     */
    public String toJson() {
        return MAPPER.writeValueAsString(this);
    }

    /**
     * The links that have the same context.
     *
     * @param anchor the URL of the context, or {@code null} if it is not specified
     * @param relations the targets of the links for each relation type
     */
    @JsonInclude(NON_NULL)
    public record LinkContext(String anchor, @JsonAnyGetter @JsonAnySetter Map<String, List<Target>> relations) {

        /**
         * Create a link context.
         */
        public LinkContext {
            relations = copyOf(relations);
        }
    }

    /**
     * The target of a link.
     *
     * @param href the URL of the target
     * @param type the media type of the target, or {@code null} if it is not specified
     * @param title the title of the target, or {@code null} if it is not specified
     * @param localizedTitle the {@code title*} attribute: the title of the target in one or more languages
     * @param hreflang the languages of the target
     * @param media the media that the target is intended for, or {@code null} if it is not specified
     * @param extensions the values of all other attributes
     */
    @JsonInclude(NON_NULL)
    public record Target(String href, String type, String title,
            @JsonProperty("title*") @JsonInclude(NON_EMPTY) List<LocalizedText> localizedTitle,
            @JsonInclude(NON_EMPTY) List<String> hreflang, String media,
            @JsonAnyGetter @JsonAnySetter Map<String, List<AttributeValue>> extensions) {

        /**
         * Create a link target.
         */
        public Target {
            requireNonNull(href, "The href of a link target cannot be null!");
            localizedTitle = localizedTitle == null ? List.of() : List.copyOf(localizedTitle);
            hreflang = hreflang == null ? List.of() : List.copyOf(hreflang);
            extensions = copyOf(extensions);
        }

        /**
         * Create a link target without attributes.
         *
         * @param href the URL of the target
         * @return the link target
         */
        public static Target of(final String href) {
            return new Target(href, null, null, List.of(), List.of(), null, Map.of());
        }
    }

    /**
     * A value of an extension attribute.
     */
    public sealed interface AttributeValue permits Text, LocalizedText {

        /**
         * Get the text of this value.
         *
         * @return the text
         */
        String value();

        /**
         * Create a value from a JSON string.
         *
         * @param value the text
         * @return the value
         */
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static AttributeValue of(final String value) {
            return new Text(value);
        }

        /**
         * Create a value from a JSON object.
         *
         * @param value the text
         * @param language the language tag, may be {@code null}
         * @return the value
         */
        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        static AttributeValue of(@JsonProperty("value") final String value,
                @JsonProperty("language") final String language) {
            return new LocalizedText(value, language);
        }
    }

    /**
     * A plain value.
     *
     * @param value the text
     */
    public record Text(@JsonValue String value) implements AttributeValue {

        /**
         * Create a plain value.
         */
        public Text {
            requireNonNull(value, "The text cannot be null!");
        }
    }

    /**
     * A value of an attribute whose name ends with an asterisk.
     *
     * @param value the text
     * @param language the language tag, or {@code null} if it is not specified
     */
    @JsonInclude(NON_NULL)
    public record LocalizedText(String value, String language) implements AttributeValue {

        /**
         * Create a value in a language.
         */
        public LocalizedText {
            requireNonNull(value, "The text cannot be null!");
        }
    }

    private static <T> Map<String, List<T>> copyOf(final Map<String, List<T>> map) {
        final Map<String, List<T>> copy = new LinkedHashMap<>();
        if (map != null) {
            map.forEach((name, values) -> copy.put(name, List.copyOf(values)));
        }
        return unmodifiableMap(copy);
    }
}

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
import static java.util.Locale.ROOT;

import jakarta.ws.rs.BadRequestException;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.jena.irix.IRIException;
import org.apache.jena.irix.IRIx;
import org.trellisldp.api.Linkset;
import org.trellisldp.api.Linkset.AttributeValue;
import org.trellisldp.api.Linkset.LinkContext;
import org.trellisldp.api.Linkset.LocalizedText;
import org.trellisldp.api.Linkset.Target;

/**
 * Reads a linkset from a client.
 *
 * <p>The result can always be stored and written as Link headers. All URLs are absolute.
 */
final class LinksetReader {

    // RFC 8288, Section 3.3
    private static final Pattern REGISTERED_RELATION = Pattern.compile("[a-z][a-z0-9.-]*");
    // RFC 8288, Section 3 and RFC 9110, Section 5.6.2, with the asterisk only at the end
    private static final Pattern ATTRIBUTE = Pattern.compile("[!#$%&'+.^_`|~0-9A-Za-z-]+\\*?");
    private static final Pattern LANGUAGE = Pattern.compile("[A-Za-z0-9-]*");
    // These are not attributes in a linkset, or they have a member of their own
    private static final Set<String> RESERVED_ATTRIBUTES = Set.of("anchor", "href", "hreflang", "media", "rel", "rev",
            "title", "title*", "type");

    private final IRIx base;

    /**
     * Create a reader.
     *
     * @param url the URL of the linkset, for resolving relative URLs
     */
    LinksetReader(final String url) {
        this.base = IRIx.create(url);
    }

    /**
     * Read a linkset.
     *
     * @param json the JSON document
     * @return the linkset
     * @throws BadRequestException if the document is not a valid linkset
     */
    Linkset read(final String json) {
        return new Linkset(parse(json).linkset().stream().map(this::readContext).toList());
    }

    private static Linkset parse(final String json) {
        try {
            return Linkset.fromJson(json);
        } catch (final IllegalArgumentException ex) {
            // The original message describes the implementation
            throw new BadRequestException("The request body is not a valid linkset", ex);
        }
    }

    private LinkContext readContext(final LinkContext context) {
        if (context.anchor() == null) {
            throw new BadRequestException("Every link context in a linkset must have an anchor");
        }
        final Map<String, List<Target>> relations = new LinkedHashMap<>();
        context.relations().forEach((relation, targets) ->
                relations.computeIfAbsent(readRelation(relation), name -> new ArrayList<>())
                    .addAll(targets.stream().map(this::readTarget).toList()));
        return new LinkContext(readUrl(context.anchor()), relations);
    }

    private Target readTarget(final Target target) {
        target.extensions().forEach(LinksetReader::checkAttribute);
        target.localizedTitle().forEach(LinksetReader::checkValue);
        Stream.concat(Stream.of(target.type(), target.title(), target.media()).filter(text -> text != null),
                target.hreflang().stream()).forEach(LinksetReader::checkText);
        return new Target(readUrl(target.href()), target.type(), target.title(), target.localizedTitle(),
                target.hreflang(), target.media(), target.extensions());
    }

    /**
     * Read a relation type. The comparison of relation types is not case-sensitive (RFC 8288, Section 2.1).
     */
    private static String readRelation(final String relation) {
        final String name = relation.toLowerCase(ROOT);
        if (ResourceLinks.STORAGE.equals(name) || REGISTERED_RELATION.matcher(name).matches()) {
            return name;
        }
        try {
            final URI uri = URI.create(relation);
            if (uri.isAbsolute()) {
                return uri.toASCIIString();
            }
        } catch (final IllegalArgumentException ex) {
            throw new BadRequestException("Invalid relation type in the linkset", ex);
        }
        throw new BadRequestException("A relation type must be a registered name or an absolute URL");
    }

    private String readUrl(final String url) {
        try {
            // Jena also resolves an empty reference correctly. A Link header can only have a URI in ASCII
            return URI.create(base.resolve(url).str()).toASCIIString();
        } catch (final IRIException | IllegalArgumentException ex) {
            throw new BadRequestException("Invalid URL in the linkset", ex);
        }
    }

    private static void checkAttribute(final String name, final List<AttributeValue> values) {
        if (!ATTRIBUTE.matcher(name).matches() || RESERVED_ATTRIBUTES.contains(name.toLowerCase(ROOT))) {
            throw new BadRequestException("Invalid name of a target attribute in the linkset");
        }
        // Only an attribute with an asterisk can have a language (RFC 9264, Section 4.2.4)
        final boolean localized = name.endsWith("*");
        values.forEach(value -> {
            if (localized != value instanceof LocalizedText) {
                throw new BadRequestException("Invalid value of a target attribute in the linkset");
            }
            checkValue(value);
        });
    }

    private static void checkValue(final AttributeValue value) {
        checkText(value.value());
        if (value instanceof LocalizedText text && text.language() != null
                && !LANGUAGE.matcher(text.language()).matches()) {
            throw new BadRequestException("Invalid language in the linkset");
        }
    }

    /**
     * Check that a text can be stored and used in a header. The second condition finds incomplete surrogate pairs.
     */
    private static void checkText(final String text) {
        if (text.chars().anyMatch(Character::isISOControl) || !UTF_8.newEncoder().canEncode(text)) {
            throw new BadRequestException("Invalid character in the linkset");
        }
    }
}

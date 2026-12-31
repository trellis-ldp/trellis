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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.URLEncoder;
import java.util.stream.Stream;

import org.trellisldp.api.Linkset;
import org.trellisldp.api.Linkset.AttributeValue;
import org.trellisldp.api.Linkset.LocalizedText;
import org.trellisldp.api.Linkset.Target;

/**
 * Writes the links of a resource as the values of Link headers.
 *
 * @see <a href="https://www.rfc-editor.org/rfc/rfc8288#section-3">RFC 8288: Link Serialisation in HTTP Headers</a>
 */
final class LinkHeaders {

    /**
     * Write links as headers.
     *
     * @param linkset the links
     * @param url the URL of the resource in the response. A link with another context has an anchor
     * @return the value of a Link header for each link
     */
    static Stream<String> from(final Linkset linkset, final String url) {
        return linkset.linkset().stream().flatMap(context -> {
            final String anchor = url.equals(context.anchor()) ? null : context.anchor();
            return context.relations().entrySet().stream().flatMap(relation -> relation.getValue().stream()
                    .map(target -> toHeader(relation.getKey(), anchor, target)));
        });
    }

    private static String toHeader(final String relation, final String anchor, final Target target) {
        final StringBuilder header = new StringBuilder("<").append(target.href()).append('>');
        add(header, "rel", relation);
        add(header, "anchor", anchor);
        add(header, "type", target.type());
        // A header can have only one title in each form (RFC 8288, Section 3.4.1)
        final boolean localized = !target.localizedTitle().isEmpty();
        if (!localized || isAscii(target.title())) {
            add(header, "title", target.title());
        }
        target.localizedTitle().stream().limit(1).forEach(title -> add(header, "title*", title));
        target.hreflang().forEach(language -> add(header, "hreflang", language));
        add(header, "media", target.media());
        target.extensions().forEach((name, values) -> values.forEach(value -> add(header, name, value)));
        return header.toString();
    }

    private static void add(final StringBuilder header, final String name, final AttributeValue value) {
        if (value instanceof LocalizedText text) {
            addEncoded(header, name, text);
        } else {
            add(header, name, value.value());
        }
    }

    private static void add(final StringBuilder header, final String name, final String value) {
        if (value != null && isAscii(value)) {
            header.append("; ").append(name).append("=\"").append(value.replace("\\", "\\\\").replace("\"", "\\\""))
                .append('"');
        } else if (value != null) {
            addEncoded(header, name + "*", new LocalizedText(value, null));
        }
    }

    /**
     * Add a parameter in the encoding for other characters than ASCII (RFC 8187, Section 3.2).
     */
    private static void addEncoded(final StringBuilder header, final String name, final LocalizedText text) {
        header.append("; ").append(name).append("=UTF-8'").append(text.language() == null ? "" : text.language())
            .append('\'').append(URLEncoder.encode(text.value(), UTF_8).replace("+", "%20").replace("*", "%2A"));
    }

    private static boolean isAscii(final String value) {
        return value == null || US_ASCII.newEncoder().canEncode(value);
    }

    private LinkHeaders() {
        // Prevent instantiation
    }
}

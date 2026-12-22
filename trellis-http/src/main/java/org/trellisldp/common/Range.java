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
package org.trellisldp.common;

import static java.lang.Long.parseLong;
import static java.util.Locale.ROOT;
import static org.slf4j.LoggerFactory.getLogger;

import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;

/**
 * A single byte range from an HTTP Range header, as defined by RFC 9110, Section 14.
 *
 * <p>
 * A range takes one of three forms: a closed range ({@code bytes=0-499}), with both positions; an open-ended
 * range ({@code bytes=500-}), with no {@code last} position; or a suffix range ({@code bytes=-500}), with no
 * {@code first} position, where {@code last} holds the suffix length. Use {@link #resolve(long)} to apply a
 * range to a representation of a known length.
 *
 * @param first the first byte position, or {@code null} for a suffix range
 * @param last the last byte position (inclusive), the suffix length for a suffix range, or {@code null} for
 *             an open-ended range
 * @author acoburn
 */
public record Range(Long first, Long last) {

    private static final Logger LOGGER = getLogger(Range.class);
    private static final String BYTES = "bytes";
    private static final Pattern RANGE_SPEC = Pattern.compile("(\\d+)-(\\d*)|-(\\d+)");

    /**
     * Create a byte range.
     *
     * @param first the first byte position, or {@code null} for a suffix range
     * @param last the last byte position, the suffix length or {@code null}
     */
    public Range {
        if (first == null && last == null) {
            throw new IllegalArgumentException("A byte range requires a first position or a suffix length");
        }
        if (first != null && first < 0 || last != null && last < 0) {
            throw new IllegalArgumentException("Byte range positions may not be negative");
        }
        if (first != null && last != null && last < first) {
            throw new IllegalArgumentException("The last byte position may not precede the first");
        }
    }

    /**
     * Get a Range object from a header value.
     *
     * <p>
     * Only a single byte range is returned. A header with another range unit, with more than one range or with
     * invalid syntax yields {@code null}: the server then ignores the header and sends the full representation.
     *
     * @param value the header value
     * @return the Range object or null if the value does not hold a single byte range
     */
    public static Range valueOf(final String value) {
        final String[] specs = rangeSpecs(value);
        if (specs != null && specs.length == 1) {
            return parseSpec(specs[0]);
        }
        return null;
    }

    /**
     * Check whether a Range header value is malformed.
     *
     * <p>
     * A header with a range unit other than {@code bytes} is not malformed: RFC 9110 requires that it be ignored.
     * A byte range header is malformed if any of its ranges is invalid.
     *
     * @param value the header value
     * @return true if the value is a byte range header with invalid syntax
     */
    public static boolean isMalformed(final String value) {
        if (value == null) {
            return false;
        }
        final int idx = value.indexOf('=');
        if (idx < 0) {
            return true;
        }
        final String[] specs = rangeSpecs(value);
        if (specs == null) {
            // Another range unit
            return false;
        }
        for (final String spec : specs) {
            if (parseSpec(spec) == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolve this range against a representation of the given length.
     *
     * <p>
     * A last position beyond the end of the representation is reduced to the final byte. A range is not
     * satisfiable if its first position is not less than the length or if it is a suffix range of length zero.
     *
     * @param length the length of the representation, in bytes
     * @return a closed range with both positions within the representation, or empty if the range is not
     *         satisfiable
     */
    public Optional<Range> resolve(final long length) {
        if (first == null) {
            if (last == 0 || length == 0) {
                return Optional.empty();
            }
            return Optional.of(new Range(Math.max(0, length - last), length - 1));
        }
        if (first >= length) {
            return Optional.empty();
        }
        return Optional.of(new Range(first, last == null ? length - 1 : Math.min(last, length - 1)));
    }

    private static String[] rangeSpecs(final String value) {
        if (value != null) {
            final int idx = value.indexOf('=');
            if (idx > 0 && BYTES.equals(value.substring(0, idx).trim().toLowerCase(ROOT))) {
                return value.substring(idx + 1).trim().split("\\s*,\\s*", -1);
            }
        }
        return null;
    }

    private static Range parseSpec(final String spec) {
        final var matcher = RANGE_SPEC.matcher(spec);
        if (matcher.matches()) {
            try {
                if (matcher.group(3) != null) {
                    return new Range(null, parseLong(matcher.group(3)));
                }
                final long first = parseLong(matcher.group(1));
                final Long last = matcher.group(2).isEmpty() ? null : parseLong(matcher.group(2));
                if (last == null || last >= first) {
                    return new Range(first, last);
                }
            } catch (final NumberFormatException ex) {
                LOGGER.debug("Invalid Range request: {}", ex.getMessage());
            }
        }
        return null;
    }
}

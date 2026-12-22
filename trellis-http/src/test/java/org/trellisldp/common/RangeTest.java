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

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;

import org.junit.jupiter.api.Test;

/**
 * @author acoburn
 */
class RangeTest {

    @Test
    void testRange() {
        assertEquals(new Range(1L, 10L), Range.valueOf("bytes=1-10"), "Check a closed range");
    }

    @Test
    void testSingleByteRange() {
        assertEquals(new Range(5L, 5L), Range.valueOf("bytes=5-5"), "A single-byte range is valid");
    }

    @Test
    void testOpenEndedRange() {
        assertEquals(new Range(500L, null), Range.valueOf("bytes=500-"), "Check an open-ended range");
    }

    @Test
    void testSuffixRange() {
        assertEquals(new Range(null, 500L), Range.valueOf("bytes=-500"), "Check a suffix range");
    }

    @Test
    void testCaseInsensitiveUnit() {
        assertEquals(new Range(1L, 10L), Range.valueOf("Bytes=1-10"), "The range unit is case-insensitive");
    }

    @Test
    void testLargeRange() {
        assertEquals(new Range(3_000_000_000L, null), Range.valueOf("bytes=3000000000-"),
                "Byte positions beyond 2 GiB are valid");
    }

    @Test
    void testInvalidRange() {
        assertNull(Range.valueOf("bytes=10-1"), "Check invalid range");
        assertTrue(Range.isMalformed("bytes=10-1"), "A reversed range is malformed");
    }

    @Test
    void testInvalidNumbers() {
        assertNull(Range.valueOf("bytes=1-15.5"), "Check invalid numbers");
        assertTrue(Range.isMalformed("bytes=1-15.5"), "A decimal position is malformed");
    }

    @Test
    void testMultipleRanges() {
        assertNull(Range.valueOf("bytes=1-15, 20-24"), "Multiple ranges are ignored");
        assertFalse(Range.isMalformed("bytes=1-15, 20-24"), "Multiple ranges are not malformed");
        assertTrue(Range.isMalformed("bytes=1-15, 24-20"), "Any invalid range is malformed");
    }

    @Test
    void testOtherUnit() {
        assertNull(Range.valueOf("items=1-10"), "Another range unit is ignored");
        assertFalse(Range.isMalformed("items=1-10"), "Another range unit is not malformed");
    }

    @Test
    void testInvalidValues() {
        assertNull(Range.valueOf("bytes=1-foo"), "Check invalid values");
        assertTrue(Range.isMalformed("bytes=1-foo"), "Check malformed values");
        assertTrue(Range.isMalformed("bytes="), "An empty range set is malformed");
        assertTrue(Range.isMalformed("bytes=-"), "A range without positions is malformed");
    }

    @Test
    void testInvalidInput() {
        assertNull(Range.valueOf("blahblahblah"), "Check invalid input");
        assertTrue(Range.isMalformed("blahblahblah"), "Check malformed input");
    }

    @Test
    void testNullInput() {
        assertNull(Range.valueOf(null), "Check null input");
        assertFalse(Range.isMalformed(null), "A missing header is not malformed");
    }

    @Test
    void testInvalidConstruction() {
        assertThrows(IllegalArgumentException.class, () -> new Range(null, null), "Positions are required");
        assertThrows(IllegalArgumentException.class, () -> new Range(-1L, 5L), "Positions are not negative");
        assertThrows(IllegalArgumentException.class, () -> new Range(1L, -5L), "Positions are not negative");
        assertThrows(IllegalArgumentException.class, () -> new Range(10L, 5L), "Ranges are not reversed");
    }

    @Test
    void testResolveClosedRange() {
        final Range range = new Range(1L, 10L);
        assertEquals(Optional.of(new Range(1L, 10L)), range.resolve(100), "Check a range within the content");
        assertEquals(Optional.of(new Range(1L, 4L)), range.resolve(5), "Check a range past the end");
        assertEquals(Optional.empty(), range.resolve(1), "Check a range starting past the end");
    }

    @Test
    void testResolveOpenEndedRange() {
        final Range range = new Range(5L, null);
        assertEquals(Optional.of(new Range(5L, 99L)), range.resolve(100), "Check an open-ended range");
        assertEquals(Optional.empty(), range.resolve(5), "Check an open-ended range past the end");
    }

    @Test
    void testResolveSuffixRange() {
        final Range range = new Range(null, 10L);
        assertEquals(Optional.of(new Range(90L, 99L)), range.resolve(100), "Check a suffix range");
        assertEquals(Optional.of(new Range(0L, 4L)), range.resolve(5), "Check a suffix longer than the content");
        assertEquals(Optional.empty(), range.resolve(0), "Check a suffix of empty content");
        assertEquals(Optional.empty(), new Range(null, 0L).resolve(100), "Check a zero-length suffix");
    }
}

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
package org.trellisldp.access;

import static org.junit.jupiter.api.Assertions.*;
import static org.trellisldp.api.AccessAction.*;

import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.trellisldp.api.AccessAction;
import org.trellisldp.http.Prefer;
import org.trellisldp.vocabulary.Trellis;

class RequiredAccessTest {

    private static final Prefer REPRESENTATION = Prefer.valueOf("return=representation");

    @ParameterizedTest
    @MethodSource
    void testMethods(final String method, final AccessAction resource, final AccessAction auxiliary) {
        assertEquals(Set.of(resource), RequiredAccess.from(method, null, false).actions());
        assertEquals(Set.of(auxiliary), RequiredAccess.from(method, null, true).actions());
        assertEquals(Set.of(resource), RequiredAccess.from(method, Prefer.valueOf("return=minimal"), false).actions());
        assertFalse(RequiredAccess.from(method, null, false).isFull());
    }

    static Stream<Arguments> testMethods() {
        return Stream.of(
                Arguments.of("GET", READ, READ),
                Arguments.of("HEAD", READ, READ),
                Arguments.of("OPTIONS", READ, READ),
                Arguments.of("PUT", MODIFY, MODIFY),
                Arguments.of("PATCH", MODIFY, MODIFY),
                Arguments.of("POST", CREATE, MODIFY),
                Arguments.of("DELETE", DELETE, MODIFY));
    }

    @Test
    void testRepresentation() {
        assertEquals(Set.of(MODIFY, READ), RequiredAccess.from("PUT", REPRESENTATION, false).actions());
        assertEquals(Set.of(MODIFY, READ), RequiredAccess.from("PATCH", REPRESENTATION, true).actions());
        assertEquals(Set.of(READ), RequiredAccess.from("GET", REPRESENTATION, false).actions());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    void testAudit(final String method) {
        final Prefer prefer = Prefer.valueOf("return=representation; include=\"" + Trellis.PreferAudit.getURI() + "\"");
        assertTrue(RequiredAccess.from(method, prefer, false).isFull());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROPFIND", "get", ""})
    void testUnknownMethod(final String method) {
        assertTrue(RequiredAccess.from(method, null, false).isFull());
    }
}

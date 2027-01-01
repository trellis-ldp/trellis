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

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AccessConstraintTest {

    @Test
    void testJson() {
        final List<AccessConstraint> constraints = List.of(
                new AccessConstraint("client", "isAnyOf", List.of("https://app.example/\"id\"", "b")),
                new AccessConstraint("unknown", "other", List.of()));
        assertEquals(constraints, AccessConstraint.fromJson(AccessConstraint.toJson(constraints)));
        assertEquals("[{\"leftOperand\":\"client\",\"operator\":\"eq\",\"rightOperand\":[\"a\"]}]",
                AccessConstraint.toJson(List.of(new AccessConstraint("client", "eq", List.of("a")))));
        assertEquals(List.of(), AccessConstraint.fromJson("[]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "null", "{}", "[null]", "[{}]",
        "[{\"leftOperand\":\"client\",\"operator\":\"eq\"}]",
        "[{\"leftOperand\":\"client\",\"operator\":\"eq\",\"rightOperand\":[\"a\"],\"unit\":\"b\"}]"})
    void testInvalidJson(final String json) {
        assertThrows(IllegalArgumentException.class, () -> AccessConstraint.fromJson(json));
    }
}

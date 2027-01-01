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
import static org.trellisldp.api.AccessClients.ANY;
import static org.trellisldp.api.AccessClients.NONE;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class AccessClientsTest {

    @Test
    void testOperators() {
        assertEquals(allow("a"), AccessClients.of(List.of(client("eq", "a"))));
        assertEquals(exclude("a"), AccessClients.of(List.of(client("neq", "a"))));
        assertEquals(allow("a", "b"), AccessClients.of(List.of(client("isAnyOf", "a", "b"))));
        assertEquals(allow("a"), AccessClients.of(List.of(client("isAllOf", "a", "a"))));
        assertEquals(exclude("a", "b"), AccessClients.of(List.of(client("isNoneOf", "a", "b"))));
    }

    @Test
    void testInvalidConstraints() {
        for (final AccessConstraint constraint : List.of(client("eq", "a", "b"), client("neq", "a", "b"),
                    client("isAllOf", "a", "b"), client("isNoneOf"), client("isAnyOf"), client("gt", "a"))) {
            assertEquals(NONE, AccessClients.of(List.of(constraint)), "Check " + constraint);
            assertEquals(NONE, AccessClients.of(List.of(client("neq", "c"), constraint)), "Check " + constraint);
        }
    }

    @Test
    void testSeveralConstraints() {
        final AccessConstraint some = client("isAnyOf", "a", "b");
        final AccessConstraint others = client("isAnyOf", "b", "c");
        final AccessConstraint except = client("neq", "b");
        assertEquals(allow("b"), AccessClients.of(List.of(some, others)));
        assertEquals(allow("a"), AccessClients.of(List.of(some, except)));
        assertEquals(allow("a"), AccessClients.of(List.of(except, some)));
        assertEquals(exclude("b", "c"), AccessClients.of(List.of(except, client("neq", "c"))));
        assertEquals(ANY, AccessClients.of(List.of()));
        assertEquals(ANY, AccessClients.of(List.of(new AccessConstraint("purpose", "eq", List.of("a")))));
    }

    @Test
    void testMatches() {
        assertEquals(List.of(true, true, true), check(ANY));
        assertEquals(List.of(false, false, false), check(NONE));
        assertEquals(List.of(true, false, false), check(allow("a")));
        assertEquals(List.of(false, true, false), check(exclude("a")));
    }

    /* Check a client that is named, another one, and one that is not known. */
    private static List<Boolean> check(final AccessClients clients) {
        return Stream.of("a", "b", null).map(clients::matches).toList();
    }

    private static AccessConstraint client(final String operator, final String... values) {
        return new AccessConstraint("client", operator, List.of(values));
    }

    private static AccessClients allow(final String... values) {
        return new AccessClients(Set.of(values), false);
    }

    private static AccessClients exclude(final String... values) {
        return new AccessClients(Set.of(values), true);
    }
}

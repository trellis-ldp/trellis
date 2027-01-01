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

import static java.time.temporal.ChronoUnit.HOURS;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.trellisldp.api.AccessAction.*;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.trellisldp.api.AccessAction;
import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.Session;
import org.trellisldp.api.StorageAccess;
import org.trellisldp.http.HttpSession;
import org.trellisldp.vocabulary.Trellis;

class AccessEvaluatorTest {

    private static final String APP = "https://app.example/id";
    private static final String OTHER_APP = "https://other.example/id";
    private static final String ADMIN_APP = "https://admin.example/id";
    private static final String RESEARCH = "https://purpose.example/research";
    private static final String TEACHING = "https://purpose.example/teaching";
    private static final Node CONTROLLER = createURI("https://id.example/controller");
    private static final Node AGENT = createURI("https://id.example/agent");
    private static final StorageAccess STORAGE = new StorageAccess(Set.of(CONTROLLER), Set.of(APP));
    private static final RequiredAccess READ_ACCESS = new RequiredAccess(Set.of(READ));
    private static final RequiredAccess FULL_ACCESS = new RequiredAccess(Set.of());

    private final AccessEvaluator evaluator = new AccessEvaluator();

    @AfterEach
    void clearConfiguration() {
        System.clearProperty(AccessEvaluator.CONFIG_AUTH_ADMIN_APPLICATIONS);
    }

    @Test
    void testFullAccess() {
        final AccessDecision decision = evaluator.evaluate(new HttpSession(CONTROLLER, null, APP), STORAGE,
                FULL_ACCESS, () -> fail("The permissions are not needed"));
        assertTrue(decision.allowed());
        assertTrue(decision.getPurposeLinks().isEmpty());
    }

    @ParameterizedTest
    @MethodSource
    void testController(final Node agent, final String client, final Set<String> trusted, final boolean expected) {
        final StorageAccess storage = new StorageAccess(Set.of(CONTROLLER), trusted);
        final Session session = new HttpSession(agent, null, client);
        assertEquals(expected, evaluator.hasFullAccess(session, storage));
        assertEquals(expected, evaluator.evaluate(session, storage, FULL_ACCESS, List::of).allowed());
        assertEquals(expected, evaluator.evaluate(session, storage, READ_ACCESS, List::of).allowed());
    }

    static Stream<Arguments> testController() {
        return Stream.of(
                Arguments.of(CONTROLLER, APP, Set.of(APP), true),
                Arguments.of(CONTROLLER, APP, Set.of("*"), true),
                Arguments.of(CONTROLLER, CONTROLLER.getURI(), Set.of(), true),
                Arguments.of(CONTROLLER, APP, Set.of(), false),
                Arguments.of(CONTROLLER, OTHER_APP, Set.of(APP), false),
                Arguments.of(CONTROLLER, APP + "/", Set.of(APP), false),
                Arguments.of(CONTROLLER, null, Set.of(APP), false),
                Arguments.of(CONTROLLER, null, Set.of("*"), false),
                Arguments.of(AGENT, APP, Set.of(APP), false),
                Arguments.of(AGENT, AGENT.getURI(), Set.of("*"), false),
                Arguments.of(AGENT, CONTROLLER.getURI(), Set.of(), false),
                Arguments.of(Trellis.AnonymousAgent, null, Set.of("*"), false));
    }

    @ParameterizedTest
    @CsvSource({
        "https://admin.example/id, https://admin.example/id, true",
        "'https://one.example, https://admin.example/id', https://admin.example/id, true",
        "*, https://other.example/id, true",
        "'', https://id.example/agent, true",
        "'', https://admin.example/id, false",
        "*, , false",
        "https://admin.example/id, https://other.example/id, false",
        "https://admin.example/id, https://app.example/id, false"})
    void testAdministrator(final String applications, final String client, final boolean expected) {
        System.setProperty(AccessEvaluator.CONFIG_AUTH_ADMIN_APPLICATIONS, applications);
        final Session session = new HttpSession(Trellis.AdministratorAgent, AGENT, client);
        assertEquals(expected, new AccessEvaluator().hasFullAccess(session, STORAGE));
    }

    @Test
    void testAdministratorWhoIsController() {
        assertTrue(evaluator.hasFullAccess(new HttpSession(Trellis.AdministratorAgent, CONTROLLER, APP), STORAGE));
    }

    @Test
    void testAdministratorFromSubject() {
        // The agent comes from the token, not from the role
        System.setProperty(AccessEvaluator.CONFIG_AUTH_ADMIN_APPLICATIONS, "*");
        final Session session = new HttpSession(Trellis.AdministratorAgent, null, ADMIN_APP);
        assertFalse(new AccessEvaluator().hasFullAccess(session, STORAGE));
    }

    @Test
    void testUser() {
        assertEquals(AGENT, AccessEvaluator.getUser(new HttpSession(AGENT)));
        assertEquals(AGENT, AccessEvaluator.getUser(new HttpSession(AGENT, CONTROLLER)));
        assertEquals(AGENT, AccessEvaluator.getUser(new HttpSession(Trellis.AdministratorAgent, AGENT)));
        assertEquals(Trellis.AnonymousAgent, AccessEvaluator.getUser(new HttpSession()));
    }

    @Test
    void testActions() {
        final AccessPermission read = permission(READ);
        final AccessPermission modify = permission(MODIFY);
        final RequiredAccess both = new RequiredAccess(Set.of(READ, MODIFY));
        assertTrue(isAllowed(READ_ACCESS, read));
        assertTrue(isAllowed(READ_ACCESS, modify, read));
        assertTrue(isAllowed(both, modify, read));
        assertFalse(isAllowed(READ_ACCESS));
        assertFalse(isAllowed(READ_ACCESS, modify));
        assertFalse(isAllowed(both, read));
        assertFalse(isAllowed(both, modify));
        assertFalse(isAllowed(FULL_ACCESS, permission(READ, MODIFY, CREATE, DELETE)));
    }

    @ParameterizedTest
    @CsvSource({
        "eq, https://app.example/id, true",
        "eq, https://other.example/id, false",
        "eq, https://app.example/id https://app.example/id, false",
        "neq, https://other.example/id, true",
        "neq, https://app.example/id, false",
        "neq, https://other.example/id https://app.example/id, false",
        "isAnyOf, https://other.example/id https://app.example/id, true",
        "isAnyOf, https://other.example/id, false",
        "isAllOf, https://app.example/id, true",
        "isAllOf, https://other.example/id https://app.example/id, false",
        "isNoneOf, https://other.example/id, true",
        "isNoneOf, https://other.example/id https://app.example/id, false",
        "lt, https://other.example/id, false",
        "unknown, https://app.example/id, false"})
    void testClient(final String operator, final String values, final boolean expected) {
        final AccessPermission permission = permission(constraint("client", operator, values.split(" ")));
        assertEquals(expected, isAllowed(READ_ACCESS, permission));
        assertFalse(evaluator.evaluate(new HttpSession(AGENT), STORAGE, READ_ACCESS, () -> List.of(permission))
                .allowed(), "A request without a client was allowed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"eq", "neq", "isAnyOf", "isAllOf", "isNoneOf", "lt", "lteq", "gt", "gteq"})
    void testNoValues(final String operator) {
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("client", operator))));
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("dateTime", operator))));
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("purpose", operator))));
    }

    @ParameterizedTest
    @CsvSource({
        "lt, false, false, true",
        "lteq, false, true, true",
        "gt, true, false, false",
        "gteq, true, true, false",
        "eq, false, true, false",
        "neq, true, false, true",
        "isAnyOf, false, false, false"})
    void testDateTime(final String operator, final boolean past, final boolean present, final boolean future) {
        final Session session = new HttpSession(AGENT, null, APP);
        final Instant time = session.getCreated();
        assertEquals(past, checkDateTime(session, operator, time.minus(1, HOURS)));
        assertEquals(present, checkDateTime(session, operator, time));
        assertEquals(future, checkDateTime(session, operator, time.plus(1, HOURS)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2000-01-01T00:00:00", "2000-01-01", "yesterday", ""})
    void testInvalidDateTime(final String value) {
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("dateTime", "gt", value))));
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("dateTime", "neq", value))));
    }

    @Test
    void testDateTimeOffset() {
        assertTrue(isAllowed(READ_ACCESS, permission(constraint("dateTime", "gt", "2000-01-01T00:00:00+02:00"))));
    }

    @Test
    void testAllConstraints() {
        final AccessConstraint client = constraint("client", "eq", APP);
        final AccessConstraint started = constraint("dateTime", "gteq", "2000-01-01T00:00:00Z");
        final AccessConstraint expired = constraint("dateTime", "lteq", "2000-06-01T00:00:00Z");
        assertTrue(isAllowed(READ_ACCESS, permission(client, started)));
        assertFalse(isAllowed(READ_ACCESS, permission(client, started, expired)));
        assertFalse(isAllowed(READ_ACCESS, permission(client, constraint("unknown", "eq", APP))));
        assertTrue(isAllowed(READ_ACCESS, permission(client, expired), permission(client)));
    }

    @Test
    void testPurpose() {
        final AccessPermission research = permission(constraint("purpose", "eq", RESEARCH));
        final AccessPermission either = permission(constraint("purpose", "isAnyOf", TEACHING, RESEARCH));
        assertEquals(List.of(RESEARCH), getPurposes(READ_ACCESS, research));
        assertEquals(List.of(RESEARCH, TEACHING), getPurposes(READ_ACCESS, either));
        assertEquals(List.of(RESEARCH, TEACHING), getPurposes(READ_ACCESS, research, either));
        // The agent may use the data for any purpose
        assertEquals(List.of(), getPurposes(READ_ACCESS, research, permission(READ)));
        // These permissions do not allow the request
        assertEquals(List.of(RESEARCH), getPurposes(READ_ACCESS, research, permission(MODIFY),
                    permission(constraint("purpose", "eq", TEACHING), constraint("client", "eq", OTHER_APP))));
        // An agent has to satisfy every constraint of a permission
        assertEquals(List.of(RESEARCH), getPurposes(READ_ACCESS, permission(
                        constraint("purpose", "isAnyOf", TEACHING, RESEARCH),
                        constraint("purpose", "eq", RESEARCH))));
        // The response depends on the permission to read
        assertEquals(List.of(RESEARCH), getPurposes(new RequiredAccess(Set.of(READ, MODIFY)), research,
                    permission(MODIFY)));
    }

    @Test
    void testInvalidPurpose() {
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("purpose", "neq", RESEARCH))));
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("purpose", "eq", RESEARCH, TEACHING))));
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("purpose", "eq", "not a URI"))));
        assertFalse(isAllowed(READ_ACCESS, permission(constraint("purpose", "eq", RESEARCH),
                        constraint("purpose", "eq", TEACHING))));
    }

    @Test
    void testPurposeLink() {
        final AccessDecision decision = new AccessDecision(true, Set.of(URI.create(RESEARCH)));
        assertEquals(List.of("<" + RESEARCH + ">; rel=\"http://www.w3.org/ns/odrl/2/purpose\""),
                decision.getPurposeLinks().stream().map(Object::toString).toList());
    }

    private boolean isAllowed(final RequiredAccess required, final AccessPermission... permissions) {
        return evaluate(required, permissions).allowed();
    }

    private List<String> getPurposes(final RequiredAccess required, final AccessPermission... permissions) {
        final AccessDecision decision = evaluate(required, permissions);
        assertTrue(decision.allowed());
        return decision.getPurposeLinks().stream().map(link -> link.getUri().toString()).toList();
    }

    private AccessDecision evaluate(final RequiredAccess required, final AccessPermission... permissions) {
        return evaluator.evaluate(new HttpSession(AGENT, null, APP), STORAGE, required, () -> List.of(permissions));
    }

    private boolean checkDateTime(final Session session, final String operator, final Instant value) {
        final AccessPermission permission = permission(constraint("dateTime", operator, value.toString()));
        return evaluator.evaluate(session, STORAGE, READ_ACCESS, () -> List.of(permission)).allowed();
    }

    private static AccessPermission permission(final AccessAction... actions) {
        return new AccessPermission(Set.of(actions), List.of());
    }

    private static AccessPermission permission(final AccessConstraint... constraints) {
        return new AccessPermission(Set.of(READ), List.of(constraints));
    }

    private static AccessConstraint constraint(final String operand, final String operator, final String... values) {
        return new AccessConstraint(operand, operator, List.of(values));
    }
}

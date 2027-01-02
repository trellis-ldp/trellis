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
package org.trellisldp.test;

import static java.util.Comparator.comparing;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.trellisldp.api.AccessAction.DELETE;
import static org.trellisldp.api.AccessAction.MODIFY;
import static org.trellisldp.api.AccessAction.READ;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.AccessClients;
import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessFilter;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.AccessTarget;
import org.trellisldp.api.AccessViewer;
import org.trellisldp.api.GrantPermission;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.vocabulary.LDP;

/**
 * Tests for every {@link AccessService}.
 *
 * <p>Other tests may use the same storage, so each test has its own agents and resources.
 */
public interface AccessServiceTests {

    Node ROOT = createURI(TRELLIS_DATA_PREFIX);

    AccessPermission READ_ONLY = new AccessPermission(Set.of(READ), List.of());

    /**
     * Get the service to test.
     * @return the service
     */
    AccessService getAccessService();

    /**
     * Get a service for the resources in the same storage, which already has a root container.
     * @return the service
     */
    ResourceService getResourceService();

    @Test
    default void testGetGrant() {
        final AccessService svc = getAccessService();
        final Node other = createResource(null);
        final AccessDocument grant = document(ROOT);
        svc.createGrant(grant, List.of(permission(newAgent(), ROOT, true)));
        assertEquals(of(grant), svc.getGrant(ROOT, grant.identifier(), null), "Check the stored grant");
        assertEquals(empty(), svc.getGrant(other, grant.identifier(), null), "Check a different storage");
        assertEquals(empty(), svc.getGrant(ROOT, UUID.randomUUID(), null), "Check a grant that doesn't exist");
    }

    @Test
    default void testSingleTarget() {
        final Node agent = newAgent();
        final Node container = createResource(ROOT);
        final Node child = createResource(container);
        createGrant(permission(agent, container, false));
        assertEquals(List.of(READ_ONLY), getPermissions(container, agent), "Check the target");
        assertEquals(List.of(), getPermissions(child, agent), "Check a member of the target");
        assertEquals(List.of(), getPermissions(ROOT, agent), "Check the parent of the target");
    }

    @Test
    default void testCollectionTarget() {
        final Node agent = newAgent();
        final Node container = createResource(ROOT);
        final Node child = createResource(container);
        createGrant(permission(agent, container, true));
        assertEquals(List.of(READ_ONLY), getPermissions(container, agent), "Check the container");
        assertEquals(List.of(READ_ONLY), getPermissions(child, agent), "Check a member");
        assertEquals(List.of(READ_ONLY), getPermissions(createResource(child), agent), "Check a later descendant");
        assertEquals(List.of(), getPermissions(ROOT, agent), "Check the parent");
        assertEquals(List.of(), getPermissions(createResource(ROOT), agent), "Check a sibling");
        assertEquals(List.of(), getPermissions(createURI(container.getURI() + "/missing"), agent),
                "Check a resource that doesn't exist");
    }

    @Test
    default void testAssignees() {
        final Node agent = newAgent();
        final Node resource = createResource(ROOT);
        final AccessPermission modify = new AccessPermission(Set.of(MODIFY), List.of());
        createGrant(new GrantPermission(agent, Set.of(new AccessTarget(resource, false)), modify));
        assertEquals(List.of(), getPermissions(resource, newAgent()), "Check another agent");

        createGrant(permission(FOAF.Agent.asNode(), resource, false));
        assertEquals(List.of(READ_ONLY), getPermissions(resource, newAgent()), "Check the permission for everyone");
        assertEquals(Set.of(READ_ONLY, modify), new HashSet<>(getPermissions(resource, agent)),
                "Check that the permissions are combined");
    }

    @Test
    default void testSeveralPermissions() {
        final Node agent = newAgent();
        final Node first = createResource(ROOT);
        final Node second = createResource(first);
        final AccessPermission permission = new AccessPermission(Set.of(READ, DELETE), List.of(
                    new AccessConstraint("client", "isAnyOf", List.of("https://app.example/\"a\\b\"", "} ?now")),
                    new AccessConstraint("unknown", "other", List.of())));
        createGrant(new GrantPermission(agent, Set.of(new AccessTarget(first, true), new AccessTarget(first, false),
                        new AccessTarget(second, false)), permission), permission(agent, second, false));
        assertEquals(List.of(permission), getPermissions(first, agent), "Check a resource that is two targets");
        final List<AccessPermission> permissions = getPermissions(second, agent);
        assertEquals(2, permissions.size(), "Check that each permission is found once");
        assertEquals(Set.of(permission, READ_ONLY), new HashSet<>(permissions), "Check both permissions");
    }

    @Test
    default void testRevokeGrant() {
        final AccessService svc = getAccessService();
        final Node agent = newAgent();
        final Node resource = createResource(ROOT);
        final AccessDocument grant = createGrant(permission(agent, resource, true));
        final AccessDocument other = createGrant(permission(agent, resource, true));
        assertEquals(2, getPermissions(resource, agent).size(), "Check both grants");

        svc.revokeGrant(createResource(null), grant.identifier());
        svc.revokeGrant(ROOT, UUID.randomUUID());
        assertEquals(of(grant), svc.getGrant(ROOT, grant.identifier(), null), "Check that the storage has to match");
        assertEquals(2, getPermissions(resource, agent).size(), "Check that nothing was revoked");

        svc.revokeGrant(ROOT, grant.identifier());
        svc.revokeGrant(ROOT, grant.identifier());
        assertEquals(empty(), svc.getGrant(ROOT, grant.identifier(), null), "Check the revoked grant");
        assertEquals(of(other), svc.getGrant(ROOT, other.identifier(), null), "Check the other grant");
        assertEquals(List.of(READ_ONLY), getPermissions(resource, agent), "Check that one permission is left");
    }

    @Test
    default void testInvalidTargets() {
        final AccessService svc = getAccessService();
        final Node agent = newAgent();
        final Node resource = createResource(ROOT);
        final Node storage = createResource(null);
        final Node deleted = createResource(ROOT);
        delete(deleted);
        final Node missing = newIdentifier();
        for (final Node target : List.of(missing, deleted, storage, createResource(storage))) {
            final AccessDocument grant = document(ROOT);
            final List<GrantPermission> permissions = List.of(permission(agent, resource, false),
                    permission(agent, target, false));
            assertThrows(StorageConflictException.class, () -> svc.createGrant(grant, permissions),
                    "Check that the target is rejected");
            assertEquals(empty(), svc.getGrant(ROOT, grant.identifier(), null), "Check that the grant is not stored");
        }
        assertEquals(List.of(), getPermissions(resource, agent), "Check that no permission is stored");

        final AccessDocument grant = document(missing);
        final List<GrantPermission> permissions = List.of(permission(agent, missing, true));
        assertThrows(StorageConflictException.class, () -> svc.createGrant(grant, permissions),
                "Check a storage that doesn't exist");
        assertThrows(StorageConflictException.class, () -> svc.createGrant(grant, List.of()),
                "Check a storage that doesn't exist, without any targets");
    }

    @Test
    default void testDeletedTarget() {
        final Node agent = newAgent();
        final Node container = createResource(ROOT);
        final Node child = createResource(container);
        createGrant(permission(agent, container, true), permission(agent, child, false));
        assertEquals(2, getPermissions(child, agent).size(), "Check the resource");
        delete(child);
        assertEquals(List.of(), getPermissions(child, agent), "Check the deleted resource");
        assertEquals(List.of(READ_ONLY), getPermissions(container, agent), "Check its container");
    }

    @Test
    default void testListGrants() {
        final AccessService svc = getAccessService();
        final Node storage = createResource(null);
        final Node agent = newAgent();
        final List<AccessDocument> grants = Stream.generate(() -> createGrant(storage,
                    permission(agent, storage, false), permission(newAgent(), storage, true))).limit(5)
            .sorted(comparing(grant -> grant.identifier().toString())).toList();
        final AccessDocument revoked = createGrant(storage, permission(agent, storage, true));
        svc.revokeGrant(storage, revoked.identifier());
        createGrant(permission(agent, ROOT, true));

        for (final AccessViewer viewer : Arrays.asList(null, new AccessViewer(agent, null))) {
            assertEquals(grants, svc.getGrants(storage, viewer, AccessFilter.ALL, null, 10), "Check all of the grants");
            assertEquals(grants.subList(0, 2), svc.getGrants(storage, viewer, AccessFilter.ALL, null, 2),
                    "Check the first page");
            assertEquals(grants.subList(2, 4), svc.getGrants(storage, viewer, AccessFilter.ALL,
                        grants.get(1).identifier(), 2), "Check the second page");
            assertEquals(List.of(), svc.getGrants(storage, viewer, AccessFilter.ALL, grants.get(4).identifier(), 2),
                    "Check the end of the list");
            assertEquals(5, svc.countGrants(storage, viewer, AccessFilter.ALL), "Check the number of grants");
        }
    }

    @Test
    default void testVisibleGrants() {
        final Node storage = createResource(null);
        final Node agent = newAgent();
        final String client = "https://app.example/\"a\\b\"";
        final AccessDocument open = createGrant(storage, permission(agent, storage, true));
        final AccessDocument allowed = createGrant(storage, permission(agent, storage, "isAnyOf", client, "b"));
        final AccessDocument excluded = createGrant(storage, permission(agent, storage, "isNoneOf", client, "b"));
        final AccessDocument invalid = createGrant(storage, permission(agent, storage, "unknown", client));
        final AccessDocument everyone = createGrant(storage, permission(FOAF.Agent.asNode(), storage, true));
        final AccessDocument other = createGrant(storage, permission(newAgent(), storage, true));
        // The client is checked with the permission of the agent, and not with another one
        final AccessDocument mixed = createGrant(storage, permission(agent, storage, "eq", "c"),
                permission(newAgent(), storage, true));
        final List<AccessDocument> grants = List.of(open, allowed, excluded, invalid, everyone, other, mixed);

        checkVisible(storage, null, grants, grants);
        checkVisible(storage, new AccessViewer(agent, client), grants, List.of(open, allowed));
        checkVisible(storage, new AccessViewer(agent, "c"), grants, List.of(open, excluded, mixed));
        checkVisible(storage, new AccessViewer(agent, null), grants, List.of(open));
        checkVisible(storage, new AccessViewer(newAgent(), client), grants, List.of());
    }

    @Test
    default void testFilterGrants() {
        final Node storage = createResource(null);
        final Node container = createResource(storage);
        final Node child = createResource(container);
        final Node agent = newAgent();
        final Node other = newAgent();
        final AccessTarget single = new AccessTarget(container, false);
        final AccessTarget collection = new AccessTarget(container, true);
        final AccessTarget member = new AccessTarget(child, false);
        final AccessDocument first = createGrant(storage, permission(agent, container, false));
        final AccessDocument second = createGrant(storage, permission(other, container, true));
        final AccessDocument third = createGrant(storage, new GrantPermission(agent, Set.of(single, member),
                    new AccessPermission(Set.of(READ, MODIFY), List.of())));
        // No single permission here has both the first agent and the collection
        final AccessDocument fourth = createGrant(storage, permission(agent, child, false),
                permission(other, container, true));

        checkFilter(storage, new AccessFilter(agent, Set.of(), Set.of()), List.of(first, third, fourth));
        checkFilter(storage, new AccessFilter(newAgent(), Set.of(), Set.of()), List.of());
        checkFilter(storage, new AccessFilter(null, Set.of(single), Set.of()), List.of(first, third));
        checkFilter(storage, new AccessFilter(null, Set.of(collection), Set.of()), List.of(second, fourth));
        checkFilter(storage, new AccessFilter(null, Set.of(single, member), Set.of()), List.of(third));
        checkFilter(storage, new AccessFilter(null, Set.of(new AccessTarget(newIdentifier(), false)), Set.of()),
                List.of());
        checkFilter(storage, new AccessFilter(agent, Set.of(collection), Set.of()), List.of());
        checkFilter(storage, new AccessFilter(null, Set.of(), Set.of(READ)), List.of(first, second, third, fourth));
        checkFilter(storage, new AccessFilter(null, Set.of(), Set.of(READ, MODIFY)), List.of(third));
        checkFilter(storage, new AccessFilter(agent, Set.of(member), Set.of(READ)), List.of(third, fourth));

        final AccessFilter filter = new AccessFilter(other, Set.of(), Set.of());
        assertEquals(List.of(fourth), getAccessService().getGrants(storage, new AccessViewer(agent, null), filter,
                    null, 10), "Check that a filter doesn't change what an agent can see");
    }

    @Test
    default void testRequest() {
        final AccessService svc = getAccessService();
        final Node other = createResource(null);
        final Node agent = newAgent();
        final Node resource = createResource(ROOT);
        final AccessDocument request = createRequest(ROOT, permission(agent, resource, true));
        final AccessDocument second = createRequest(ROOT, permission(agent, resource, true));
        assertEquals(of(request), svc.getRequest(ROOT, request.identifier(), null), "Check the stored request");
        assertEquals(of(request), svc.getRequest(ROOT, request.identifier(), agent), "Check the requester");
        assertEquals(empty(), svc.getRequest(ROOT, request.identifier(), newAgent()), "Check another agent");
        assertEquals(empty(), svc.getRequest(other, request.identifier(), null), "Check a different storage");

        // A request is not a grant
        assertEquals(List.of(), getPermissions(resource, agent), "Check that the request gives no access");
        assertEquals(empty(), svc.getGrant(ROOT, request.identifier(), null), "Check that there is no grant");
        final AccessDocument grant = createGrant(permission(agent, resource, true));
        assertEquals(empty(), svc.getRequest(ROOT, grant.identifier(), null), "Check that a grant is not a request");
        svc.revokeGrant(ROOT, request.identifier());
        svc.deleteRequest(ROOT, grant.identifier());
        svc.deleteRequest(other, request.identifier());
        svc.deleteRequest(ROOT, UUID.randomUUID());
        assertEquals(of(request), svc.getRequest(ROOT, request.identifier(), null), "Check that it was not deleted");
        assertEquals(of(grant), svc.getGrant(ROOT, grant.identifier(), null), "Check that the grant was not deleted");

        svc.deleteRequest(ROOT, request.identifier());
        svc.deleteRequest(ROOT, request.identifier());
        assertEquals(empty(), svc.getRequest(ROOT, request.identifier(), null), "Check the deleted request");
        assertEquals(List.of(second), svc.getRequests(ROOT, agent, AccessFilter.ALL, null, 10), "Check the other one");
    }

    @Test
    default void testRequestTargets() {
        final AccessService svc = getAccessService();
        final Node storage = createResource(null);
        final Node agent = newAgent();
        final String prefix = newIdentifier().getURI();
        // Anyone can choose these targets, so they can have any length and any characters
        for (final Node target : List.of(createURI(prefix), createURI(prefix + "/" + "a\u00e9".repeat(5000)),
                    createURI(prefix + "> ?now } ; \"\\u003e' \n#"))) {
            final AccessDocument request = createRequest(storage, permission(agent, target, false));
            assertEquals(of(request), svc.getRequest(storage, request.identifier(), agent), "Check the request");
            checkRequests(storage, null, new AccessFilter(null, Set.of(new AccessTarget(target, false)), Set.of()),
                    List.of(request));
        }
        final AccessDocument request = document(newIdentifier());
        final List<GrantPermission> permissions = List.of(permission(agent, storage, true));
        assertThrows(StorageConflictException.class, () -> svc.createRequest(request, permissions),
                "Check a storage that doesn't exist");
        assertThrows(StorageConflictException.class, () -> svc.createRequest(request, List.of()),
                "Check a storage that doesn't exist, without any targets");
    }

    @Test
    default void testListRequests() {
        final AccessService svc = getAccessService();
        final Node storage = createResource(null);
        final Node agent = newAgent();
        final List<AccessDocument> requests = Stream.generate(() -> createRequest(storage,
                    permission(agent, storage, false), permission(agent, storage, true))).limit(5)
            .sorted(comparing(request -> request.identifier().toString())).toList();
        createRequest(ROOT, permission(agent, storage, true));
        createGrant(storage, permission(agent, storage, true));

        for (final Node viewer : Arrays.asList(null, agent)) {
            assertEquals(requests, svc.getRequests(storage, viewer, AccessFilter.ALL, null, 10),
                    "Check all of the requests");
            assertEquals(requests.subList(0, 2), svc.getRequests(storage, viewer, AccessFilter.ALL, null, 2),
                    "Check the first page");
            assertEquals(requests.subList(2, 4), svc.getRequests(storage, viewer, AccessFilter.ALL,
                        requests.get(1).identifier(), 2), "Check the second page");
            assertEquals(5, svc.countRequests(storage, viewer, AccessFilter.ALL), "Check the number of requests");
        }
    }

    @Test
    default void testFilterRequests() {
        final Node storage = createResource(null);
        final Node container = newIdentifier();
        final Node child = newIdentifier();
        final Node agent = newAgent();
        final Node other = newAgent();
        final AccessTarget single = new AccessTarget(container, false);
        final AccessTarget collection = new AccessTarget(container, true);
        final AccessTarget member = new AccessTarget(child, false);
        final AccessDocument first = createRequest(storage, permission(agent, container, false));
        final AccessDocument second = createRequest(storage, permission(other, container, true));
        final AccessDocument third = createRequest(storage, new GrantPermission(agent, Set.of(single, member),
                    new AccessPermission(Set.of(READ, MODIFY), List.of())));
        // No single permission here has both the child and the collection
        final AccessDocument fourth = createRequest(storage, permission(agent, child, false),
                permission(agent, container, true));

        checkRequests(storage, null, AccessFilter.ALL, List.of(first, second, third, fourth));
        checkRequests(storage, agent, AccessFilter.ALL, List.of(first, third, fourth));
        checkRequests(storage, newAgent(), AccessFilter.ALL, List.of());
        checkRequests(storage, null, new AccessFilter(agent, Set.of(), Set.of()), List.of(first, third, fourth));
        checkRequests(storage, null, new AccessFilter(null, Set.of(single), Set.of()), List.of(first, third));
        checkRequests(storage, null, new AccessFilter(null, Set.of(collection), Set.of()), List.of(second, fourth));
        checkRequests(storage, agent, new AccessFilter(null, Set.of(collection), Set.of()), List.of(fourth));
        checkRequests(storage, null, new AccessFilter(null, Set.of(member, single), Set.of()), List.of(third));
        checkRequests(storage, null, new AccessFilter(null, Set.of(member, collection), Set.of()), List.of());
        checkRequests(storage, null, new AccessFilter(null, Set.of(), Set.of(READ, MODIFY)), List.of(third));
        checkRequests(storage, agent, new AccessFilter(other, Set.of(), Set.of()), List.of());
    }

    private void checkRequests(final Node storage, final Node agent, final AccessFilter filter,
            final List<AccessDocument> expected) {
        final AccessService svc = getAccessService();
        assertEquals(Set.copyOf(expected), Set.copyOf(svc.getRequests(storage, agent, filter, null, 10)),
                "Check the requests for " + filter);
        assertEquals(expected.size(), svc.countRequests(storage, agent, filter), "Check the number of requests");
    }

    private AccessDocument createRequest(final Node storage, final GrantPermission... permissions) {
        final AccessDocument request = document(storage);
        getAccessService().createRequest(request, List.of(permissions));
        return request;
    }

    private void checkVisible(final Node storage, final AccessViewer viewer, final List<AccessDocument> grants,
            final List<AccessDocument> expected) {
        final AccessService svc = getAccessService();
        assertEquals(Set.copyOf(expected), Set.copyOf(svc.getGrants(storage, viewer, AccessFilter.ALL, null, 10)),
                "Check the list for " + viewer);
        assertEquals(expected.size(), svc.countGrants(storage, viewer, AccessFilter.ALL), "Check the number of grants");
        for (final AccessDocument grant : grants) {
            assertEquals(of(grant).filter(expected::contains), svc.getGrant(storage, grant.identifier(), viewer),
                    "Check each grant for " + viewer);
        }
    }

    private void checkFilter(final Node storage, final AccessFilter filter, final List<AccessDocument> expected) {
        final AccessService svc = getAccessService();
        assertEquals(Set.copyOf(expected), Set.copyOf(svc.getGrants(storage, null, filter, null, 10)),
                "Check the grants for " + filter);
        assertEquals(expected.size(), svc.countGrants(storage, null, filter), "Check the number of grants");
    }

    /**
     * Create a document with content that is easy to change by accident.
     * @param storage the storage
     * @return the document
     */
    default AccessDocument document(final Node storage) {
        return new AccessDocument(UUID.randomUUID(), storage,
                "{ \"type\": [\"AccessGrant\"],\n  \"a\": \"\\\"} ?now \\u00e9 \u00e9\", \"B\": 1.0 }", Instant.now());
    }

    /**
     * Create a permission to read one target.
     * @param agent the assignee
     * @param target the target
     * @param collection whether the target is a collection
     * @return the permission
     */
    default GrantPermission permission(final Node agent, final Node target, final boolean collection) {
        return new GrantPermission(agent, Set.of(new AccessTarget(target, collection)), READ_ONLY);
    }

    private static GrantPermission permission(final Node agent, final Node target, final String operator,
            final String... clients) {
        return new GrantPermission(agent, Set.of(new AccessTarget(target, true)), new AccessPermission(Set.of(READ),
                    List.of(new AccessConstraint(AccessClients.CLIENT, operator, List.of(clients)))));
    }

    private AccessDocument createGrant(final GrantPermission... permissions) {
        return createGrant(ROOT, permissions);
    }

    private AccessDocument createGrant(final Node storage, final GrantPermission... permissions) {
        final AccessDocument grant = document(storage);
        getAccessService().createGrant(grant, List.of(permissions));
        return grant;
    }

    private List<AccessPermission> getPermissions(final Node resource, final Node agent) {
        return getAccessService().getPermissions(resource, agent);
    }

    /* A resource without a parent is the root container of another storage. */
    private Node createResource(final Node parent) {
        final Node identifier = newIdentifier();
        final Metadata.Builder builder = Metadata.builder(identifier).interactionModel(LDP.BasicContainer);
        if (parent != null) {
            builder.container(parent);
        }
        getResourceService().create(builder.build(), DatasetGraphFactory.create());
        return identifier;
    }

    private void delete(final Node identifier) {
        getResourceService().delete(Metadata.builder(identifier).interactionModel(LDP.BasicContainer)
                .container(ROOT).build());
    }

    private static Node newIdentifier() {
        return createURI(TRELLIS_DATA_PREFIX + UUID.randomUUID());
    }

    /**
     * Create the identifier of an agent that no other test has.
     * @return the identifier
     */
    static Node newAgent() {
        return createURI("https://example.com/agent/" + UUID.randomUUID());
    }
}

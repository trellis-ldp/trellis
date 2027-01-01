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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.AccessTarget;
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
        assertEquals(of(grant), svc.getGrant(ROOT, grant.identifier()), "Check the stored grant");
        assertEquals(empty(), svc.getGrant(other, grant.identifier()), "Check a different storage");
        assertEquals(empty(), svc.getGrant(ROOT, UUID.randomUUID()), "Check a grant that doesn't exist");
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
        assertEquals(of(grant), svc.getGrant(ROOT, grant.identifier()), "Check that the storage has to match");
        assertEquals(2, getPermissions(resource, agent).size(), "Check that nothing was revoked");

        svc.revokeGrant(ROOT, grant.identifier());
        svc.revokeGrant(ROOT, grant.identifier());
        assertEquals(empty(), svc.getGrant(ROOT, grant.identifier()), "Check the revoked grant");
        assertEquals(of(other), svc.getGrant(ROOT, other.identifier()), "Check the other grant");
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
            assertEquals(empty(), svc.getGrant(ROOT, grant.identifier()), "Check that the grant is not stored");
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

    private AccessDocument createGrant(final GrantPermission... permissions) {
        final AccessDocument grant = document(ROOT);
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

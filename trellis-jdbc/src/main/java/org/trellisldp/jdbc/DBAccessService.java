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
package org.trellisldp.jdbc;

import static java.time.ZoneOffset.UTC;
import static java.util.stream.Collectors.toSet;
import static org.trellisldp.jdbc.DBQueries.inTransaction;
import static org.trellisldp.jdbc.DBQueries.query;
import static org.trellisldp.jdbc.DBQueries.update;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.trellisldp.api.AccessAction;
import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.AccessTarget;
import org.trellisldp.api.GrantPermission;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;

/**
 * A service that stores access grants in a database.
 */
@ApplicationScoped
public class DBAccessService implements AccessService {

    @Inject
    DataSource ds;

    @Override
    public void createGrant(final AccessDocument grant, final List<GrantPermission> permissions) {
        try {
            inTransaction(ds, conn -> {
                final int rows = update(conn, """
                        INSERT INTO access_grant (id, storage_id, content, created)
                        SELECT ?, id, ?::json, ? FROM resource WHERE subject = ?""",
                        grant.identifier(), grant.content(), grant.created().atOffset(UTC), grant.storage().getURI());
                if (rows == 0) {
                    throw new StorageConflictException("There is no storage at " + grant.storage());
                }
                for (final GrantPermission permission : permissions) {
                    addPermission(conn, grant, permission);
                }
            });
        } catch (final SQLException ex) {
            throw new TrellisRuntimeException("Could not store access grant " + grant.identifier(), ex);
        }
    }

    @Override
    public Optional<AccessDocument> getGrant(final Node storage, final UUID identifier) {
        return query(ds, """
                SELECT g.content, g.created FROM access_grant g JOIN resource r ON r.id = g.storage_id
                WHERE g.id = ? AND r.subject = ? AND g.revoked IS NULL""",
                rs -> new AccessDocument(identifier, storage, rs.getString("content"),
                    rs.getObject("created", OffsetDateTime.class).toInstant()),
                identifier, storage.getURI()).stream().findFirst();
    }

    @Override
    public void revokeGrant(final Node storage, final UUID identifier) {
        // One statement, so that the grant and its targets always agree
        update(ds, """
                WITH revoked_grant AS (
                    UPDATE access_grant SET revoked = clock_timestamp()
                    WHERE id = ? AND revoked IS NULL
                        AND storage_id = (SELECT id FROM resource WHERE subject = ?)
                    RETURNING id, revoked)
                UPDATE access_target t SET revoked = g.revoked
                FROM revoked_grant g JOIN access_permission p ON p.grant_id = g.id
                WHERE t.permission_id = p.id""", identifier, storage.getURI());
    }

    @Override
    public List<AccessPermission> getPermissions(final Node resource, final Node agent) {
        // A resource that was deleted has no rows in the closure table
        return query(ds, """
                SELECT p.actions, p.constraints FROM access_permission p
                WHERE p.id IN (
                    SELECT t.permission_id FROM resource r
                    JOIN resource_closure c ON c.descendant_id = r.id
                    JOIN access_target t ON t.target_id = c.ancestor_id
                    WHERE r.subject = ? AND t.assignee IN (?, ?) AND t.revoked IS NULL
                        AND (t.collection OR c.depth = 0))""",
                DBAccessService::toPermission, resource.getURI(), agent.getURI(), FOAF.Agent.getURI());
    }

    private static void addPermission(final Connection conn, final AccessDocument grant,
            final GrantPermission permission) throws SQLException {
        final String[] actions = permission.permission().actions().stream().map(AccessAction::name)
            .toArray(String[]::new);
        final long id = query(conn, """
                INSERT INTO access_permission (grant_id, actions, constraints) VALUES (?, ?, ?::jsonb)
                RETURNING id""", rs -> rs.getLong(1), grant.identifier(), actions,
                AccessConstraint.toJson(permission.permission().constraints())).get(0);

        final List<AccessTarget> targets = List.copyOf(permission.targets());
        // The closure table has only resources that exist, and the storage is an ancestor of everything in it
        final int rows = update(conn, """
                INSERT INTO access_target (permission_id, assignee, target_id, collection)
                SELECT ?, ?, r.id, t.collection FROM unnest(?::text[], ?::boolean[]) AS t (subject, collection)
                JOIN resource r ON r.subject = t.subject
                JOIN resource_closure c ON c.descendant_id = r.id
                JOIN resource s ON s.id = c.ancestor_id
                WHERE s.subject = ?""", id, permission.assignee().getURI(),
                targets.stream().map(target -> target.resource().getURI()).toArray(String[]::new),
                targets.stream().map(AccessTarget::collection).toArray(Boolean[]::new), grant.storage().getURI());
        if (rows != targets.size()) {
            throw new StorageConflictException("A target of an access grant is not in the storage " + grant.storage());
        }
    }

    private static AccessPermission toPermission(final ResultSet rs) throws SQLException {
        return new AccessPermission(Stream.of((String[]) rs.getArray("actions").getArray()).map(AccessAction::valueOf)
                .collect(toSet()), AccessConstraint.fromJson(rs.getString("constraints")));
    }
}

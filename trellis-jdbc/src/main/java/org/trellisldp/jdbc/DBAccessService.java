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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.trellisldp.api.AccessAction;
import org.trellisldp.api.AccessClients;
import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessFilter;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.AccessTarget;
import org.trellisldp.api.AccessViewer;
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
    public Optional<AccessDocument> getGrant(final Node storage, final UUID identifier, final AccessViewer viewer) {
        final Selection grants = select(storage, viewer, AccessFilter.ALL);
        grants.add("AND " + grants.column + " = ?", identifier);
        return list(storage, grants).stream().findFirst();
    }

    @Override
    public List<AccessDocument> getGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter,
            final UUID after, final int limit) {
        final Selection grants = select(storage, viewer, filter);
        if (after != null) {
            grants.add("AND " + grants.column + " > ?", after);
        }
        grants.add("ORDER BY " + grants.column + " LIMIT ?", limit);
        return list(storage, grants);
    }

    @Override
    public long countGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter) {
        final Selection grants = select(storage, viewer, filter);
        return query(ds, "SELECT count(DISTINCT " + grants.column + ")" + grants.sql, rs -> rs.getLong(1),
                grants.params.toArray()).get(0);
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

    /* The page is found first, in an index that has the same order, so that only its own grants are read. */
    private List<AccessDocument> list(final Node storage, final Selection grants) {
        return query(ds, """
                SELECT id, content, created FROM access_grant WHERE id IN (SELECT DISTINCT %s%s) ORDER BY id"""
                .formatted(grants.column, grants.sql), rs -> toDocument(rs, storage), grants.params.toArray());
    }

    private static Selection select(final Node storage, final AccessViewer viewer, final AccessFilter filter) {
        if (viewer != null) {
            final Selection visible = selectPermissions(storage, viewer.agent());
            visible.add("""
                    AND ((p.clients_excluded AND p.clients = '{}')
                        OR (?::text = ANY (p.clients)) != p.clients_excluded)""", viewer.client());
            if (!AccessFilter.ALL.equals(filter)) {
                final Selection matches = selectMatches(storage, filter);
                visible.add("AND t.grant_id IN (SELECT t.grant_id" + matches.sql + ")", matches.params.toArray());
            }
            return visible;
        }
        if (!AccessFilter.ALL.equals(filter)) {
            return selectMatches(storage, filter);
        }
        final Selection all = new Selection("g.id");
        all.add("""
                FROM access_grant g WHERE g.revoked IS NULL
                    AND g.storage_id = (SELECT id FROM resource WHERE subject = ?)""", storage.getURI());
        return all;
    }

    private static Selection selectMatches(final Node storage, final AccessFilter filter) {
        final Selection matches = selectPermissions(storage, filter.assignee());
        if (!filter.actions().isEmpty()) {
            matches.add("AND p.actions @> ?::text[]", (Object) toArray(filter.actions()));
        }
        for (final AccessTarget target : filter.targets()) {
            matches.add("""
                    AND p.id IN (
                        SELECT t.permission_id FROM access_target t JOIN resource r ON r.id = t.target_id
                        WHERE r.subject = ? AND t.collection = ? AND t.revoked IS NULL)""",
                    target.resource().getURI(), target.collection());
        }
        return matches;
    }

    private static Selection selectPermissions(final Node storage, final Node assignee) {
        final Selection permissions = new Selection("t.grant_id");
        permissions.add("""
                FROM access_target t JOIN access_permission p ON p.id = t.permission_id WHERE t.revoked IS NULL
                    AND t.storage_id = (SELECT id FROM resource WHERE subject = ?)""", storage.getURI());
        if (assignee != null) {
            permissions.add("AND t.assignee = ?", assignee.getURI());
        }
        return permissions;
    }

    /**
     * The part of a query that finds grants.
     */
    private static final class Selection {
        private final String column;
        private final StringBuilder sql = new StringBuilder();
        private final List<Object> params = new ArrayList<>();

        Selection(final String column) {
            this.column = column;
        }

        void add(final String part, final Object... values) {
            sql.append(' ').append(part);
            params.addAll(Arrays.asList(values));
        }
    }

    private static void addPermission(final Connection conn, final AccessDocument grant,
            final GrantPermission permission) throws SQLException {
        final List<AccessConstraint> constraints = permission.permission().constraints();
        final AccessClients clients = AccessClients.of(constraints);
        final long id = query(conn, """
                INSERT INTO access_permission (grant_id, actions, constraints, clients, clients_excluded)
                VALUES (?, ?, ?::jsonb, ?, ?)
                RETURNING id""", rs -> rs.getLong(1), grant.identifier(),
                toArray(permission.permission().actions()),
                AccessConstraint.toJson(constraints), clients.values().toArray(String[]::new),
                clients.excluded()).get(0);

        final List<AccessTarget> targets = List.copyOf(permission.targets());
        // The closure table has only resources that exist, and the storage is an ancestor of everything in it
        final int rows = update(conn, """
                INSERT INTO access_target (permission_id, grant_id, assignee, storage_id, target_id, collection)
                SELECT ?, ?, ?, s.id, r.id, t.collection FROM unnest(?::text[], ?::boolean[]) AS t (subject, collection)
                JOIN resource r ON r.subject = t.subject
                JOIN resource_closure c ON c.descendant_id = r.id
                JOIN resource s ON s.id = c.ancestor_id
                WHERE s.subject = ?""", id, grant.identifier(), permission.assignee().getURI(),
                targets.stream().map(target -> target.resource().getURI()).toArray(String[]::new),
                targets.stream().map(AccessTarget::collection).toArray(Boolean[]::new), grant.storage().getURI());
        if (rows != targets.size()) {
            throw new StorageConflictException("A target of an access grant is not in the storage " + grant.storage());
        }
    }

    private static String[] toArray(final Set<AccessAction> actions) {
        return actions.stream().map(AccessAction::name).toArray(String[]::new);
    }

    private static AccessDocument toDocument(final ResultSet rs, final Node storage) throws SQLException {
        return new AccessDocument(rs.getObject("id", UUID.class), storage, rs.getString("content"),
                rs.getObject("created", OffsetDateTime.class).toInstant());
    }

    private static AccessPermission toPermission(final ResultSet rs) throws SQLException {
        return new AccessPermission(Stream.of((String[]) rs.getArray("actions").getArray()).map(AccessAction::valueOf)
                .collect(toSet()), AccessConstraint.fromJson(rs.getString("constraints")));
    }
}

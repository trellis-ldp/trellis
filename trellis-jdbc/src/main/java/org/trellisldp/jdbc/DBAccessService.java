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
 * A service that stores access requests and access grants in a database.
 */
@ApplicationScoped
public class DBAccessService implements AccessService {

    private static final String ACCESS_GRANT = "access_grant";
    private static final String ACCESS_REQUEST = "access_request";

    @Inject
    DataSource ds;

    @Override
    public void createRequest(final AccessDocument request, final List<GrantPermission> permissions) {
        create(ACCESS_REQUEST, request, conn -> {
            for (final GrantPermission permission : permissions) {
                addRequestPermission(conn, request, permission);
            }
        });
    }

    @Override
    public Optional<AccessDocument> getRequest(final Node storage, final UUID identifier, final Node agent) {
        return get(storage, identifier, selectRequests(storage, agent, AccessFilter.ALL));
    }

    @Override
    public List<AccessDocument> getRequests(final Node storage, final Node agent, final AccessFilter filter,
            final UUID after, final int limit) {
        return list(storage, selectRequests(storage, agent, filter), after, limit);
    }

    @Override
    public long countRequests(final Node storage, final Node agent, final AccessFilter filter) {
        return count(selectRequests(storage, agent, filter));
    }

    @Override
    public void deleteRequest(final Node storage, final UUID identifier) {
        update(ds, """
                DELETE FROM access_request
                WHERE id = ? AND storage_id = (SELECT id FROM resource WHERE subject = ?)""",
                identifier, storage.getURI());
    }

    @Override
    public void createGrant(final AccessDocument grant, final List<GrantPermission> permissions) {
        create(ACCESS_GRANT, grant, conn -> {
            for (final GrantPermission permission : permissions) {
                addPermission(conn, grant, permission);
            }
        });
    }

    @Override
    public Optional<AccessDocument> getGrant(final Node storage, final UUID identifier, final AccessViewer viewer) {
        return get(storage, identifier, selectGrants(storage, viewer, AccessFilter.ALL));
    }

    @Override
    public List<AccessDocument> getGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter,
            final UUID after, final int limit) {
        return list(storage, selectGrants(storage, viewer, filter), after, limit);
    }

    @Override
    public long countGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter) {
        return count(selectGrants(storage, viewer, filter));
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

    private void create(final String table, final AccessDocument document, final DBQueries.Statements permissions) {
        try {
            inTransaction(ds, conn -> {
                final int rows = update(conn, """
                        INSERT INTO %s (id, storage_id, content, created)
                        SELECT ?, id, ?::json, ? FROM resource WHERE subject = ?""".formatted(table),
                        document.identifier(), document.content(), document.created().atOffset(UTC),
                        document.storage().getURI());
                if (rows == 0) {
                    throw new StorageConflictException("There is no storage at " + document.storage());
                }
                permissions.run(conn);
            });
        } catch (final SQLException ex) {
            throw new TrellisRuntimeException("Could not store access document " + document.identifier(), ex);
        }
    }

    private Optional<AccessDocument> get(final Node storage, final UUID identifier, final Selection documents) {
        documents.add("AND " + documents.column + " = ?", identifier);
        return list(storage, documents).stream().findFirst();
    }

    private List<AccessDocument> list(final Node storage, final Selection documents, final UUID after,
            final int limit) {
        if (after != null) {
            documents.add("AND " + documents.column + " > ?", after);
        }
        documents.add("ORDER BY " + documents.column + " LIMIT ?", limit);
        return list(storage, documents);
    }

    /* The page is found first, in an index that has the same order, so that only its own documents are read. */
    private List<AccessDocument> list(final Node storage, final Selection documents) {
        return query(ds, "SELECT id, content, created FROM %s WHERE id IN (SELECT DISTINCT %s%s) ORDER BY id"
                .formatted(documents.table, documents.column, documents.sql), rs -> toDocument(rs, storage),
                documents.params.toArray());
    }

    private long count(final Selection documents) {
        return query(ds, "SELECT count(DISTINCT " + documents.column + ")" + documents.sql, rs -> rs.getLong(1),
                documents.params.toArray()).get(0);
    }

    private static Selection selectRequests(final Node storage, final Node agent, final AccessFilter filter) {
        if (agent == null && AccessFilter.ALL.equals(filter)) {
            return selectAll(ACCESS_REQUEST, storage);
        }
        if (AccessFilter.ALL.equals(filter)) {
            return selectRequestPermissions(storage, agent);
        }
        final Selection matches = selectRequestPermissions(storage, filter.assignee());
        addActions(matches, filter);
        for (final AccessTarget target : filter.targets()) {
            matches.add("""
                    AND p.id IN (
                        SELECT permission_id FROM access_request_target WHERE target = ? AND collection = ?)""",
                    target.resource().getURI(), target.collection());
        }
        return agent == null ? matches : selectRequestPermissions(storage, agent).and(matches);
    }

    private static Selection selectRequestPermissions(final Node storage, final Node assignee) {
        final Selection permissions = new Selection(ACCESS_REQUEST, "p.request_id");
        permissions.add("""
                FROM access_request_permission p
                WHERE p.storage_id = (SELECT id FROM resource WHERE subject = ?)""", storage.getURI());
        if (assignee != null) {
            permissions.add("AND p.assignee = ?", assignee.getURI());
        }
        return permissions;
    }

    private static Selection selectGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter) {
        if (viewer != null) {
            final Selection visible = selectPermissions(storage, viewer.agent());
            visible.add("""
                    AND ((p.clients_excluded AND p.clients = '{}')
                        OR (?::text = ANY (p.clients)) != p.clients_excluded)""", viewer.client());
            return AccessFilter.ALL.equals(filter) ? visible : visible.and(selectMatches(storage, filter));
        }
        if (!AccessFilter.ALL.equals(filter)) {
            return selectMatches(storage, filter);
        }
        final Selection all = selectAll(ACCESS_GRANT, storage);
        all.add("AND d.revoked IS NULL");
        return all;
    }

    private static Selection selectAll(final String table, final Node storage) {
        final Selection all = new Selection(table, "d.id");
        all.add("FROM " + table + " d WHERE d.storage_id = (SELECT id FROM resource WHERE subject = ?)",
                storage.getURI());
        return all;
    }

    private static Selection selectMatches(final Node storage, final AccessFilter filter) {
        final Selection matches = selectPermissions(storage, filter.assignee());
        addActions(matches, filter);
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
        final Selection permissions = new Selection(ACCESS_GRANT, "t.grant_id");
        permissions.add("""
                FROM access_target t JOIN access_permission p ON p.id = t.permission_id WHERE t.revoked IS NULL
                    AND t.storage_id = (SELECT id FROM resource WHERE subject = ?)""", storage.getURI());
        if (assignee != null) {
            permissions.add("AND t.assignee = ?", assignee.getURI());
        }
        return permissions;
    }

    private static void addActions(final Selection permissions, final AccessFilter filter) {
        if (!filter.actions().isEmpty()) {
            permissions.add("AND p.actions @> ?::text[]", (Object) toArray(filter.actions()));
        }
    }

    /**
     * The part of a query that finds requests or grants.
     */
    private static final class Selection {
        private final String table;
        private final String column;
        private final StringBuilder sql = new StringBuilder();
        private final List<Object> params = new ArrayList<>();

        Selection(final String table, final String column) {
            this.table = table;
            this.column = column;
        }

        void add(final String part, final Object... values) {
            sql.append(' ').append(part);
            params.addAll(Arrays.asList(values));
        }

        /* Two different permissions in the same document can match. */
        Selection and(final Selection other) {
            add("AND " + column + " IN (SELECT " + other.column + other.sql + ")", other.params.toArray());
            return this;
        }
    }

    private static void addRequestPermission(final Connection conn, final AccessDocument request,
            final GrantPermission permission) throws SQLException {
        final long id = query(conn, """
                INSERT INTO access_request_permission (request_id, storage_id, assignee, actions)
                SELECT ?, id, ?, ? FROM resource WHERE subject = ?
                RETURNING id""", rs -> rs.getLong(1), request.identifier(), permission.assignee().getURI(),
                toArray(permission.permission().actions()), request.storage().getURI()).get(0);
        for (final AccessTarget target : permission.targets()) {
            update(conn, "INSERT INTO access_request_target (permission_id, target, collection) VALUES (?, ?, ?)",
                    id, target.resource().getURI(), target.collection());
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

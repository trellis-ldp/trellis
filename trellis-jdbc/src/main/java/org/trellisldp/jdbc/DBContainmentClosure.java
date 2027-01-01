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

import static org.trellisldp.jdbc.DBQueries.query;
import static org.trellisldp.jdbc.DBQueries.update;

import java.sql.Connection;
import java.sql.SQLException;

import org.trellisldp.api.TrellisRuntimeException;

/**
 * The table with the ancestors of every resource.
 *
 * <p>All changes to the table are made here, in the transaction that changes the resource. Replacing a resource does
 * not change its parent, so it does not change this table either.
 */
final class DBContainmentClosure {

    /**
     * Add a resource that has no parent.
     * @param conn the connection
     * @param id the id of the resource
     * @throws SQLException if the statement fails
     */
    static void addRoot(final Connection conn, final long id) throws SQLException {
        // Two requests can create the same resource at the same time
        update(conn, "INSERT INTO resource_closure (ancestor_id, descendant_id, depth) VALUES (?, ?, 0) "
                + "ON CONFLICT DO NOTHING", id, id);
    }

    /**
     * Add a resource below its parent.
     *
     * <p>The caller must have locked the row of the parent, so that the parent cannot be deleted at the same time.
     * @param conn the connection
     * @param id the id of the resource
     * @param parent the id of the parent
     * @throws SQLException if the statement fails
     * @throws TrellisRuntimeException if the table does not have the parent
     */
    static void addMember(final Connection conn, final long id, final long parent) throws SQLException {
        final int rows = update(conn, "INSERT INTO resource_closure (ancestor_id, descendant_id, depth) "
                + "SELECT ancestor_id, ?, depth + 1 FROM resource_closure WHERE descendant_id = ? "
                + "UNION ALL VALUES (?, ?, 0) ON CONFLICT DO NOTHING", id, parent, id, id);
        // There are at least two new rows, or none if another request just created the same resource
        if (rows == 1) {
            throw new TrellisRuntimeException("The ancestors of the parent are missing: " + parent);
        }
    }

    /**
     * Remove a resource that has no members.
     * @param conn the connection
     * @param id the id of the resource
     * @throws SQLException if the statement fails
     */
    static void remove(final Connection conn, final long id) throws SQLException {
        update(conn, "DELETE FROM resource_closure WHERE descendant_id = ?", id);
    }

    /**
     * Check whether the table has a resource.
     * @param conn the connection
     * @param id the id of the resource
     * @return true if the table has the resource
     * @throws SQLException if the query fails
     */
    static boolean contains(final Connection conn, final long id) throws SQLException {
        return query(conn, "SELECT EXISTS(SELECT 1 FROM resource_closure WHERE descendant_id = ? AND ancestor_id = ?)",
                rs -> rs.getBoolean(1), id, id).get(0);
    }

    private DBContainmentClosure() {
        // prevent instantiation
    }
}

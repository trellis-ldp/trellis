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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.trellisldp.api.TrellisRuntimeException;

/**
 * Helpers for running SQL statements with plain JDBC.
 *
 * <p>Methods that take a {@link DataSource} borrow a connection for a single statement. Methods that take a
 * {@link Connection} run on that connection, so that several statements can share a transaction. A
 * {@link SQLException} is rethrown as a {@link TrellisRuntimeException}.
 */
final class DBQueries {

    /**
     * Map the current row of a result set to a value.
     * @param <T> the type of the value
     */
    @FunctionalInterface
    interface RowMapper<T> {
        /**
         * Map the current row.
         * @param rs the result set, positioned on a row
         * @return the value
         * @throws SQLException if the row cannot be read
         */
        T map(ResultSet rs) throws SQLException;
    }

    /**
     * Statements that run on one connection.
     */
    @FunctionalInterface
    interface Statements {
        /**
         * Run the statements.
         * @param conn the connection
         * @throws SQLException if a statement fails
         */
        void run(Connection conn) throws SQLException;
    }

    /**
     * Run several statements in one transaction, which is rolled back if they throw an exception.
     * @param ds the data source
     * @param statements the statements
     * @throws SQLException if a statement fails
     */
    static void inTransaction(final DataSource ds, final Statements statements) throws SQLException {
        try (final Connection conn = ds.getConnection()) {
            if (!conn.getAutoCommit()) {
                // The connection takes part in a transaction that the caller manages, such as a JTA transaction
                statements.run(conn);
                return;
            }
            conn.setAutoCommit(false);
            try {
                statements.run(conn);
                conn.commit();
            } catch (final SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /**
     * Run a query and map every row.
     * @param <T> the type of each row value
     * @param ds the data source
     * @param sql the query
     * @param mapper the row mapper
     * @param params the query parameters
     * @return the row values
     */
    static <T> List<T> query(final DataSource ds, final String sql, final RowMapper<T> mapper,
            final Object... params) {
        try (final Connection conn = ds.getConnection()) {
            return query(conn, sql, mapper, params);
        } catch (final SQLException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    /**
     * Run a query and map every row.
     * @param <T> the type of each row value
     * @param conn the connection
     * @param sql the query
     * @param mapper the row mapper
     * @param params the query parameters
     * @return the row values
     * @throws SQLException if the query fails
     */
    static <T> List<T> query(final Connection conn, final String sql, final RowMapper<T> mapper,
            final Object... params) throws SQLException {
        try (final PreparedStatement stmt = conn.prepareStatement(sql)) {
            bind(stmt, params);
            try (final ResultSet rs = stmt.executeQuery()) {
                final List<T> results = new ArrayList<>();
                while (rs.next()) {
                    results.add(mapper.map(rs));
                }
                return results;
            }
        }
    }

    /**
     * Run an insert, update or delete statement.
     * @param ds the data source
     * @param sql the statement
     * @param params the statement parameters
     * @return the number of rows changed
     */
    static int update(final DataSource ds, final String sql, final Object... params) {
        try (final Connection conn = ds.getConnection()) {
            return update(conn, sql, params);
        } catch (final SQLException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    /**
     * Run an insert, update or delete statement.
     * @param conn the connection
     * @param sql the statement
     * @param params the statement parameters
     * @return the number of rows changed
     * @throws SQLException if the statement fails
     */
    static int update(final Connection conn, final String sql, final Object... params) throws SQLException {
        try (final PreparedStatement stmt = conn.prepareStatement(sql)) {
            bind(stmt, params);
            return stmt.executeUpdate();
        }
    }

    /**
     * Bind positional parameters to a statement.
     * @param stmt the statement
     * @param params the parameters, in order
     * @throws SQLException if a parameter cannot be bound
     */
    static void bind(final PreparedStatement stmt, final Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            stmt.setObject(i + 1, params[i]);
        }
    }

    private DBQueries() {
        // prevent instantiation
    }
}

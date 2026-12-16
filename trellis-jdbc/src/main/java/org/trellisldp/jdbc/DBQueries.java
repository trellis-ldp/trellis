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
import java.util.Optional;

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
     * Do some work with a database connection.
     * @param <T> the type of the result
     */
    @FunctionalInterface
    interface ConnectionCallback<T> {
        /**
         * Do the work.
         * @param conn the connection
         * @return the result
         * @throws SQLException if a statement fails
         */
        T apply(Connection conn) throws SQLException;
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
        return withConnection(ds, conn -> query(conn, sql, mapper, params));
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
     * Run a query and map the first row, if there is one.
     * @param <T> the type of the row value
     * @param ds the data source
     * @param sql the query
     * @param mapper the row mapper
     * @param params the query parameters
     * @return the value of the first row, if any
     */
    static <T> Optional<T> queryFirst(final DataSource ds, final String sql, final RowMapper<T> mapper,
            final Object... params) {
        return withConnection(ds, conn -> {
            try (final PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setMaxRows(1);
                bind(stmt, params);
                try (final ResultSet rs = stmt.executeQuery()) {
                    return rs.next() ? Optional.of(mapper.map(rs)) : Optional.empty();
                }
            }
        });
    }

    /**
     * Run an insert, update or delete statement.
     * @param ds the data source
     * @param sql the statement
     * @param params the statement parameters
     * @return the number of rows changed
     */
    static int update(final DataSource ds, final String sql, final Object... params) {
        return withConnection(ds, conn -> update(conn, sql, params));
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
     * Do some work with a connection borrowed from a data source.
     * @param <T> the type of the result
     * @param ds the data source
     * @param callback the work
     * @return the result
     */
    static <T> T withConnection(final DataSource ds, final ConnectionCallback<T> callback) {
        try (final Connection conn = ds.getConnection()) {
            return callback.apply(conn);
        } catch (final SQLException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    /**
     * Do some work in a single transaction, which is committed if the work completes and rolled back if it fails.
     * @param <T> the type of the result
     * @param ds the data source
     * @param callback the work
     * @return the result
     */
    static <T> T inTransaction(final DataSource ds, final ConnectionCallback<T> callback) {
        return withConnection(ds, conn -> {
            final boolean autoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                final T result = callback.apply(conn);
                conn.commit();
                return result;
            } catch (final SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(autoCommit);
            }
        });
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

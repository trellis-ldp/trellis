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

import static org.eclipse.microprofile.config.ConfigProvider.getConfig;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * DB Test Utilities.
 */
final class DBTestUtils {

    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:" + getConfig()
            .getValue("trellis.jdbc.test.postgres-container-version", String.class));

    private static DataSource datasource;

    static void initialize() {
        postgres.start();
        final PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setURL(postgres.getJdbcUrl());
        ds.setUser(postgres.getUsername());
        ds.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(ds).load().migrate();
        datasource = ds;
    }

    static synchronized DataSource setupDatabase() {
        if (datasource == null) {
            initialize();
        }
        return datasource;
    }

    /*
     * Migrate a schema of its own, so that these tests don't affect the others.
     */
    static DataSource migrate(final String schema, final String version) {
        final PGSimpleDataSource shared = (PGSimpleDataSource) setupDatabase();
        final PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setURL(shared.getURL());
        ds.setUser(shared.getUser());
        ds.setPassword(shared.getPassword());
        ds.setCurrentSchema(schema);
        Flyway.configure().dataSource(ds).defaultSchema(schema).target(version).load().migrate();
        return ds;
    }

    private DBTestUtils() {
        // prevent instantiation
    }
}

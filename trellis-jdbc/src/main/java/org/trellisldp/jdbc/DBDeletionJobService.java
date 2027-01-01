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
import static java.util.UUID.randomUUID;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.jdbc.DBQueries.query;
import static org.trellisldp.jdbc.DBQueries.update;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.sql.DataSource;

import org.apache.jena.graph.Node;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJob.State;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.api.TrellisUtils;

/**
 * A service that stores deletion jobs in a database.
 *
 * <p>Every date comes from the clock of the database, because the clocks of Trellis instances can differ.
 */
@ApplicationScoped
public class DBDeletionJobService implements DeletionJobService {

    private static final int MAX_ATTEMPTS = 5;

    @Inject
    DataSource ds;

    @Override
    public DeletionJob create(final Node target, final Node agent, final Node delegatedBy,
            final String clientIdentifier, final String baseUrl) {
        final String delegate = delegatedBy == null ? null : delegatedBy.getURI();
        // The unfinished job can finish between the two statements, and then a new one is needed
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            final List<DeletionJob> created = query(ds, """
                    INSERT INTO deletion_job (id, target, agent, delegated_by, client_id, base_url)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT (target) WHERE finished IS NULL DO NOTHING RETURNING *""",
                    DBDeletionJobService::toJob, randomUUID(), target.getURI(), agent.getURI(), delegate,
                    clientIdentifier, baseUrl);
            final List<DeletionJob> jobs = created.isEmpty()
                ? query(ds, "SELECT * FROM deletion_job WHERE target = ? AND finished IS NULL",
                        DBDeletionJobService::toJob, target.getURI()) : created;
            if (!jobs.isEmpty()) {
                return jobs.get(0);
            }
        }
        throw new TrellisRuntimeException("Could not create a deletion job for " + target);
    }

    @Override
    public Optional<DeletionJob> get(final UUID identifier) {
        return query(ds, "SELECT * FROM deletion_job WHERE id = ?", DBDeletionJobService::toJob, identifier).stream()
            .findFirst();
    }

    @Override
    public Optional<DeletionJob> claim(final Duration timeout) {
        // Workers that look for a job at the same time skip each other's rows instead of waiting
        return query(ds, """
                UPDATE deletion_job SET state = 'RUNNING', claim = ?, updated = clock_timestamp()
                WHERE id = (SELECT id FROM deletion_job
                    WHERE finished IS NULL
                        AND (claim IS NULL OR updated <= clock_timestamp() - make_interval(secs => ?))
                    ORDER BY created LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING *""", DBDeletionJobService::toJob, randomUUID(), timeout.toMillis() / 1000.0).stream()
            .findFirst();
    }

    @Override
    public boolean recordProgress(final DeletionJob job, final long checked, final long deleted) {
        return update(ds, """
                UPDATE deletion_job SET checked = ?, deleted = ?, updated = clock_timestamp()
                WHERE id = ? AND claim = ? AND finished IS NULL""",
                checked, deleted, job.identifier(), job.claim().orElse(null)) == 1;
    }

    @Override
    public boolean succeed(final DeletionJob job) {
        return finish(job, State.SUCCEEDED, null);
    }

    @Override
    public boolean fail(final DeletionJob job, final String error) {
        return finish(job, State.FAILED, error);
    }

    @Override
    public void removeFinished(final Instant before) {
        update(ds, "DELETE FROM deletion_job WHERE finished < ?", before.atOffset(UTC));
    }

    private boolean finish(final DeletionJob job, final State state, final String error) {
        return update(ds, """
                UPDATE deletion_job SET state = ?, error = ?, updated = clock_timestamp(), finished = clock_timestamp()
                WHERE id = ? AND claim = ? AND finished IS NULL""",
                state.name(), error, job.identifier(), job.claim().orElse(null)) == 1;
    }

    private static DeletionJob toJob(final ResultSet rs) throws SQLException {
        return new DeletionJob(rs.getObject("id", UUID.class), createIRI(rs.getString("target")),
                createIRI(rs.getString("agent")),
                Optional.ofNullable(rs.getString("delegated_by")).map(TrellisUtils::createIRI),
                Optional.ofNullable(rs.getString("client_id")), rs.getString("base_url"),
                State.valueOf(rs.getString("state")), rs.getLong("checked"), rs.getLong("deleted"),
                Optional.ofNullable(rs.getString("error")),
                rs.getObject("created", OffsetDateTime.class).toInstant(),
                Optional.ofNullable(rs.getObject("finished", OffsetDateTime.class)).map(OffsetDateTime::toInstant),
                Optional.ofNullable(rs.getObject("claim", UUID.class)));
    }
}

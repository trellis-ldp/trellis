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

import static java.time.Instant.ofEpochSecond;
import static java.util.Objects.requireNonNull;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.jdbc.DBQueries.query;
import static org.trellisldp.jdbc.DBQueries.update;

import jakarta.annotation.Priority;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.SortedSet;
import java.util.TreeSet;

import javax.sql.DataSource;

import org.apache.commons.rdf.api.IRI;
import org.slf4j.Logger;
import org.trellisldp.api.*;

@Decorator
@Priority(10)
public class DBWrappedMementoService implements MementoService {

    private static final Logger LOGGER = getLogger(DBWrappedMementoService.class);
    private final DataSource ds;
    private final MementoService svc;

    /**
     * Create a new DB enhanced MementoService object.
     *
     * <p>This constructor is generally used by CDI proxies and should
     * not be invoked directly.
     */
    public DBWrappedMementoService() {
        ds = null;
        svc = null;
    }

    /**
     * Create a new DB enhanced MementoService object.
     * @param ds the DataSource object
     * @param service the memento service implementation, which this object decorates
     */
    @Inject
    public DBWrappedMementoService(final DataSource ds, @Delegate final MementoService service) {
        this.ds = requireNonNull(ds, "DB connection may not be null!");
        this.svc = requireNonNull(service, "Memento service may not be null!");
    }

    @Override
    public Resource get(final IRI identifier, final Instant time) {
        return svc.get(identifier, getTime(identifier, time));
    }

    @Override
    public void put(final Resource resource) {
        if (resource.getIdentifier() == null || resource.getModified() == null) {
            LOGGER.debug("Skipping memento for a resource without an identifier or modification time: {}", resource);
            return;
        }
        svc.put(resource);
        if (svc.isEnabled()) {
            putTime(resource.getIdentifier(), resource.getModified());
        }
    }

    @Override
    public SortedSet<Instant> mementos(final IRI identifier) {
        if (!svc.isEnabled()) {
            return svc.mementos(identifier);
        }
        final SortedSet<Instant> instants = new TreeSet<>();
        query(ds, "SELECT moment FROM memento WHERE subject = ?", rs -> rs.getLong(1), identifier.getIRIString())
            .forEach(moment -> instants.add(ofEpochSecond(moment)));
        return instants;
    }

    @Override
    public boolean isEnabled() {
        return svc.isEnabled();
    }

    private Instant getTime(final IRI identifier, final Instant instant) {
        return query(ds,
                "SELECT moment FROM memento WHERE subject = ? AND moment <= ? ORDER BY moment DESC LIMIT 1",
                rs -> rs.getLong(1), identifier.getIRIString(), instant.getEpochSecond())
            .stream().findFirst().map(Instant::ofEpochSecond).orElse(instant);
    }

    private void putTime(final IRI identifier, final Instant instant) {
        try {
            update(ds, "INSERT INTO memento (subject, moment) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    identifier.getIRIString(), instant.getEpochSecond());
        } catch (final TrellisRuntimeException ex) {
            LOGGER.debug("Unable to insert memento value: {}", ex.getMessage());
        }
    }
}

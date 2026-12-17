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

import static java.time.Instant.now;
import static java.util.Arrays.asList;
import static java.util.Arrays.stream;
import static java.util.Collections.singletonMap;
import static java.util.Collections.unmodifiableSet;
import static java.util.Optional.of;
import static java.util.stream.Collectors.toMap;
import static org.apache.jena.commonsrdf.JenaCommonsRDF.toJena;
import static org.apache.jena.riot.Lang.NTRIPLES;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.jdbc.DBQueries.query;
import static org.trellisldp.jdbc.DBQueries.update;
import static org.trellisldp.jdbc.DBUtils.getObjectDatatype;
import static org.trellisldp.jdbc.DBUtils.getObjectLang;
import static org.trellisldp.jdbc.DBUtils.getObjectValue;
import static org.trellisldp.vocabulary.Trellis.PreferAccessControl;
import static org.trellisldp.vocabulary.Trellis.PreferAudit;
import static org.trellisldp.vocabulary.Trellis.PreferUserManaged;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.apache.commons.rdf.api.Dataset;
import org.apache.commons.rdf.api.Graph;
import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.RDF;
import org.apache.commons.rdf.api.Triple;
import org.apache.jena.riot.RDFDataMgr;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.IdentifierService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.RDFFactory;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.api.TrellisUtils;
import org.trellisldp.vocabulary.LDP;

/**
 * A Database-backed implementation of the Trellis ResourceService API.
 *
 * <p>Note: one can manipulate the size of a batched query by setting
 * a property for {@code trellis.db.batch-size}. By default, this
 * value is 1,000. One can also configure the persistence layer to add
 * the LDP type to the body of an RDF response by setting the environment
 * variable {@code trellis.db.ldp.type} to "true". By default, this value
 * is false.
 */
@ApplicationScoped
public class DBResourceService implements ResourceService {

    /** Copied from trellis-http in order to avoid an explicit dependency. */
    private static final String CONFIG_HTTP_EXTENSION_GRAPHS = "trellis.http.extension-graphs";

    /** Configuration key used to define a database connection url. */
    public static final String CONFIG_JDBC_URL = "trellis.jdbc.url";

    /** Configuration key used to define the size of database write batches. */
    public static final String CONFIG_JDBC_BATCH_SIZE = "trellis.jdbc.batch-size";

    /** The configuration key used to define whether to include the LDP type in an RDF body. */
    public static final String CONFIG_JDBC_LDP_TYPE = "trellis.jdbc.ldp-type";

    /** The configuration key used to define whether indirect containers are supported. */
    public static final String CONFIG_JDBC_DIRECT_CONTAINMENT = "trellis.jdbc.direct-containment";

    /** The configuration key used to define whether direct containers are supported. */
    public static final String CONFIG_JDBC_INDIRECT_CONTAINMENT = "trellis.jdbc.indirect-containment";

    private static final Logger LOGGER = getLogger(DBResourceService.class);
    private static final RDF rdf = RDFFactory.getInstance();
    private static final String ACL_EXT = "acl";

    private Supplier<String> supplier;
    private Map<String, IRI> extensions;
    private Set<IRI> supportedIxnModels;

    @Inject
    @ConfigProperty(name = CONFIG_HTTP_EXTENSION_GRAPHS)
    Optional<String[]> extensionConfig;

    @Inject
    @ConfigProperty(name = CONFIG_JDBC_BATCH_SIZE,
                    defaultValue = "1000")
    int batchSize;

    @Inject
    @ConfigProperty(name = CONFIG_JDBC_LDP_TYPE,
                    defaultValue = "true")
    boolean includeLdpType;

    @Inject
    @ConfigProperty(name = CONFIG_JDBC_DIRECT_CONTAINMENT,
                    defaultValue = "true")
    boolean supportDirectContainment;

    @Inject
    @ConfigProperty(name = CONFIG_JDBC_INDIRECT_CONTAINMENT,
                    defaultValue = "true")
    boolean supportIndirectContainment;

    @Inject
    IdentifierService idService;

    @Inject
    DataSource ds;

    @PostConstruct
    void init() {
        supplier = idService.getSupplier();
        extensions = extensionConfig.map(DBResourceService::buildExtensionMap).orElseGet(() ->
                    singletonMap(ACL_EXT, PreferAccessControl));

        final Set<IRI> ixnModels = new HashSet<>(asList(LDP.Resource, LDP.RDFSource, LDP.NonRDFSource, LDP.Container,
                    LDP.BasicContainer));
        if (supportDirectContainment) {
            ixnModels.add(LDP.DirectContainer);
        }
        if (supportIndirectContainment) {
            ixnModels.add(LDP.IndirectContainer);
        }
        supportedIxnModels = unmodifiableSet(ixnModels);
        LOGGER.info("Using database persistence with TrellisLDP");
    }

    @Override
    public void create(final Metadata metadata, final Dataset dataset) {
        LOGGER.debug("Creating: {}", metadata.getIdentifier());
        storeResource(metadata, dataset, now(), OperationType.CREATE);
    }

    @Override
    public void replace(final Metadata metadata, final Dataset dataset) {
        LOGGER.debug("Updating: {}", metadata.getIdentifier());
        storeResource(metadata, dataset, now(), OperationType.REPLACE);
    }

    @Override
    public void touch(final IRI id) {
        LOGGER.debug("Updating modification date for {}", id);
        updateResourceModification(id, now());
    }

    @Override
    public Resource get(final IRI identifier) {
        return DBResource.findResource(ds, identifier, extensions, includeLdpType,
                supportDirectContainment, supportIndirectContainment);
    }

    @Override
    public String generateIdentifier() {
        return supplier.get();
    }

    @Override
    public void add(final IRI id, final Dataset dataset) {
        final String query
            = "INSERT INTO log (resource, subject, predicate, object, lang, datatype) "
            + "VALUES (?, ?, ?, ?, ?, ?)";
        final Optional<? extends Graph> graph = dataset.getGraph(PreferAudit);
        if (graph.isEmpty()) {
            return;
        }
        try (final Connection conn = ds.getConnection()) {
            batchInsertTriples(conn, query, id.getIRIString(), graph.get(), batchSize);
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Error storing audit dataset for " + id, ex);
        }
    }

    @Override
    public Set<IRI> supportedInteractionModels() {
        return supportedIxnModels;
    }

    @Override
    public void delete(final Metadata metadata) {
        LOGGER.debug("Deleting: {}", metadata.getIdentifier());
        final Metadata md = Metadata.builder(metadata.getIdentifier()).interactionModel(LDP.Resource).build();
        final Dataset dataset = rdf.createDataset();
        try {
            storeResource(md, dataset, now(), OperationType.DELETE);
        } finally {
            DBUtils.closeDataset(dataset);
        }
    }

    private void updateResourceModification(final IRI identifier, final Instant time) {
        final String query = "UPDATE resource SET modified=? WHERE subject=?";
        try {
            update(ds, query, time.toEpochMilli(), identifier.getIRIString());
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Error updating modification date for " + identifier, ex);
        }
    }

    private static long updateResource(final Connection conn, final Metadata metadata, final Dataset dataset,
            final Instant time, final boolean isDelete) throws SQLException {

        // Update the row in place, so that the resource keeps its id
        final String query
            = "INSERT INTO resource (subject, interaction_model, modified, deleted, is_part_of, acl, "
            + "ldp_member, ldp_membership_resource, ldp_has_member_relation, ldp_is_member_of_relation, "
            + "ldp_inserted_content_relation, binary_location, binary_format) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
            + "ON CONFLICT (subject) DO UPDATE SET interaction_model = EXCLUDED.interaction_model, "
            + "modified = EXCLUDED.modified, deleted = EXCLUDED.deleted, is_part_of = EXCLUDED.is_part_of, "
            + "acl = EXCLUDED.acl, ldp_member = EXCLUDED.ldp_member, "
            + "ldp_membership_resource = EXCLUDED.ldp_membership_resource, "
            + "ldp_has_member_relation = EXCLUDED.ldp_has_member_relation, "
            + "ldp_is_member_of_relation = EXCLUDED.ldp_is_member_of_relation, "
            + "ldp_inserted_content_relation = EXCLUDED.ldp_inserted_content_relation, "
            + "binary_location = EXCLUDED.binary_location, binary_format = EXCLUDED.binary_format "
            + "RETURNING id";
        // Set ldp:insertedContentRelation only for LDP-IC and LDP-DC resources
        final String icr = asList(LDP.DirectContainer, LDP.IndirectContainer).contains(metadata.getInteractionModel())
            ? metadata.getInsertedContentRelation().orElse(LDP.MemberSubject).getIRIString() : null;

        final long id = query(conn, query, rs -> rs.getLong(1),
                metadata.getIdentifier().getIRIString(),
                metadata.getInteractionModel().getIRIString(),
                time.toEpochMilli(),
                isDelete,
                metadata.getContainer().map(IRI::getIRIString).orElse(null),
                dataset.contains(of(PreferAccessControl), null, null, null),
                metadata.getMembershipResource().map(TrellisUtils::normalizeIdentifier)
                    .map(IRI::getIRIString).orElse(null),
                metadata.getMembershipResource().map(IRI::getIRIString).orElse(null),
                metadata.getMemberRelation().map(IRI::getIRIString).orElse(null),
                metadata.getMemberOfRelation().map(IRI::getIRIString).orElse(null),
                icr,
                metadata.getBinary().map(BinaryMetadata::getIdentifier).map(IRI::getIRIString).orElse(null),
                metadata.getBinary().flatMap(BinaryMetadata::getMimeType).orElse(null)).get(0);
        // Replace any data stored by an earlier version of the resource
        update(conn, "DELETE FROM description WHERE resource_id = ?", id);
        update(conn, "DELETE FROM acl WHERE resource_id = ?", id);
        update(conn, "DELETE FROM extension WHERE resource_id = ?", id);
        return id;
    }

    private static void updateDescription(final Connection conn, final long resourceId, final Dataset dataset,
            final int batchSize) throws SQLException {
        final Optional<? extends Graph> graph = dataset.getGraph(PreferUserManaged);
        if (graph.isPresent()) {
            batchUpdateTriples(conn, resourceId, "description", graph.get(), batchSize);
        }
    }

    private static void updateAcl(final Connection conn, final long resourceId, final Dataset dataset,
            final int batchSize) throws SQLException {
        final Optional<? extends Graph> graph = dataset.getGraph(PreferAccessControl);
        if (graph.isPresent()) {
            batchUpdateTriples(conn, resourceId, "acl", graph.get(), batchSize);
        }
    }

    private static void batchUpdateTriples(final Connection conn, final long resourceId, final String table,
            final Graph graph, final int batchSize) throws SQLException {
        final String query
            = "INSERT INTO " + table + " (resource_id, subject, predicate, object, lang, datatype) "
            + "VALUES (?, ?, ?, ?, ?, ?)";
        batchInsertTriples(conn, query, resourceId, graph, batchSize);
    }

    /*
     * Insert each triple of a graph as a row, in batches.
     * The query takes six parameters: the key followed by the subject, predicate, object, lang and datatype.
     */
    private static void batchInsertTriples(final Connection conn, final String query, final Object key,
            final Graph graph, final int batchSize) throws SQLException {
        try (final PreparedStatement batch = conn.prepareStatement(query);
                final Stream<? extends Triple> triples = graph.stream()) {
            int size = 0;
            final Iterator<? extends Triple> iter = triples.iterator();
            while (iter.hasNext()) {
                final Triple triple = iter.next();
                DBQueries.bind(batch, key, ((IRI) triple.getSubject()).getIRIString(),
                        triple.getPredicate().getIRIString(), getObjectValue(triple.getObject()),
                        getObjectLang(triple.getObject()), getObjectDatatype(triple.getObject()));
                batch.addBatch();
                size++;
                if (size >= batchSize) {
                    batch.executeBatch();
                    size = 0;
                }
            }
            if (size > 0) {
                batch.executeBatch();
            }
        }
    }

    private static void updateExtension(final Connection conn, final long resourceId, final String ext,
            final Graph graph) throws SQLException {
        final String query = "INSERT INTO extension (resource_id, ext, data) VALUES (?, ?, ?)";
        update(conn, query, resourceId, ext, serializeGraph(graph));
    }

    private void storeResource(final Metadata metadata, final Dataset dataset, final Instant time,
            final OperationType opType) {
        try (final Connection conn = ds.getConnection()) {
            if (!conn.getAutoCommit()) {
                // The connection takes part in a transaction that the caller manages, such as a JTA transaction
                writeResource(conn, metadata, dataset, time, opType);
                return;
            }
            conn.setAutoCommit(false);
            try {
                writeResource(conn, metadata, dataset, time, opType);
                conn.commit();
            } catch (final SQLException | RuntimeException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (final TrellisRuntimeException ex) {
            throw ex;
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Could not update data for " + metadata.getIdentifier(), ex);
        }
    }

    private void writeResource(final Connection conn, final Metadata metadata, final Dataset dataset,
            final Instant time, final OperationType opType) throws SQLException {
        final long resourceId = updateResource(conn, metadata, dataset, time, opType == OperationType.DELETE);
        updateDescription(conn, resourceId, dataset, batchSize);
        updateAcl(conn, resourceId, dataset, batchSize);
        for (final Map.Entry<String, IRI> extension : extensions.entrySet()) {
            final Optional<? extends Graph> graph = dataset.getGraph(extension.getValue());
            if (!ACL_EXT.equals(extension.getKey()) && graph.isPresent()) {
                updateExtension(conn, resourceId, extension.getKey(), graph.get());
            }
        }
        if (opType == OperationType.DELETE) {
            // Verify that the container really is empty
            final String query = "SELECT EXISTS(SELECT 1 FROM resource WHERE is_part_of = ?)";
            if (Boolean.TRUE.equals(query(conn, query, rs -> rs.getBoolean(1),
                    metadata.getIdentifier().getIRIString()).get(0))) {
                throw new StorageConflictException("Cannot delete non-empty containers");
            }
        }
    }

    private enum OperationType {
        DELETE, CREATE, REPLACE
    }

    /*
     * Build a map suitable for extension graphs from a config string.
     * @param extensions the config values
     * @return the formatted map
     */
    static Map<String, IRI> buildExtensionMap(final String[] extensions) {
        return stream(extensions).map(item -> item.split("=")).filter(kv -> kv.length == 2)
            .filter(kv -> !kv[0].trim().isEmpty() && !kv[1].trim().isEmpty())
            .collect(toMap(kv -> kv[0].trim(), kv -> rdf.createIRI(kv[1].trim())));
    }

    /**
     * Serialize a graph into a string of N-Triples.
     * @param graph the RDF graph
     * @return the serialized form
     */
    static String serializeGraph(final Graph graph) {
        try (final StringWriter writer = new StringWriter()) {
            RDFDataMgr.write(writer, toJena(graph), NTRIPLES);
            return writer.toString();
        } catch (final IOException ex) {
            throw new UncheckedIOException("Error writing extension data", ex);
        }
    }
}

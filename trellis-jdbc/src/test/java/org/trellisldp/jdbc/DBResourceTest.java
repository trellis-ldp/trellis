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

import static java.util.Collections.singleton;
import static java.util.Collections.singletonMap;
import static java.util.Optional.of;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralLang;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.trellisldp.api.Metadata.builder;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;

import javax.sql.DataSource;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.apache.jena.vocabulary.OA;
import org.apache.jena.vocabulary.RDFS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.DefaultIdentifierService;
import org.trellisldp.api.IdentifierService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * ResourceService tests.
 */
@DisabledOnOs(WINDOWS)
class DBResourceTest {

    private static final IdentifierService idService = new DefaultIdentifierService();

    private static final Node root = createURI(TRELLIS_DATA_PREFIX);
    private static final Map<String, Node> extensions = singletonMap("acl", Trellis.PreferAccessControl);

    private static DataSource ds = DBTestUtils.setupDatabase();

    private static DBResourceService svc = buildResourceService(ds);

    @Test
    void testDisableExtendedContainers() {
        assertTrue(svc.supportedInteractionModels().contains(LDP.IndirectContainer));
        assertTrue(svc.supportedInteractionModels().contains(LDP.DirectContainer));
        final DBResourceService svc2 = new DBResourceService();
        svc2.ds = ds;
        svc2.idService = idService;
        svc2.extensionConfig = Optional.empty();
        svc2.init();
        assertFalse(svc2.supportedInteractionModels().contains(LDP.IndirectContainer));
        assertFalse(svc2.supportedInteractionModels().contains(LDP.DirectContainer));
    }

    @Test
    void getRoot() {
        assertEquals(root, DBResource.findResource(ds, root, extensions, false).getIdentifier(),
                "Check the root resource");
    }

    @Test
    void testReinit() {
        final DBResourceService svc2 = new DBResourceService();
        svc2.ds = ds;
        svc2.idService = idService;
        svc2.extensionConfig = Optional.empty();
        assertDoesNotThrow(svc2::init);
    }

    @Test
    void getNonExistent() {
        assertEquals(MISSING_RESOURCE, DBResource.findResource(ds,
                    createURI(TRELLIS_DATA_PREFIX + "other"), extensions, false),
                "Check for non-existent resource");
    }

    @Test
    void testMetadata() {
        final Resource res = DBResource.findResource(ds, root, extensions, false);
        assertFalse(res.hasMetadata(Trellis.PreferAccessControl));
        assertFalse(res.hasMetadata(createURI("http://example.com/Extension")));
    }

    @Test
    void getMembershipQuads() {
        assertAll(
            () -> assertEquals(0L, DBResource.findResource(ds, root, extensions, false, true,
                    true).stream(LDP.PreferMembership).count()),
            () -> assertEquals(0L, DBResource.findResource(ds, root, extensions, false, false,
                    false).stream(LDP.PreferMembership).count()));
    }

    @Test
    void getBinary() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "binary");
        final Node binaryIri = createURI("http://example.com/resource");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        final BinaryMetadata binary = BinaryMetadata.builder(binaryIri).mimeType("text/plain").build();
        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.NonRDFSource).container(root)
                    .binary(binary).build(), dataset));
        final var res = svc.get(identifier);
        assertTrue(res.getBinaryMetadata().isPresent());
        assertEquals(of(root), res.getContainer());
        assertFalse(res.stream(LDP.PreferContainment).anyMatch(triple ->
                triple.getSubject().equals(identifier) && triple.getPredicate().equals(DC.hasPart) &&
                triple.getObject().equals(binaryIri)));
    }

    @Test
    void getRootContent() {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, root, DC.title, createLiteralLang("A title", "eng"));
        assertDoesNotThrow(() -> svc.replace(builder(root).interactionModel(LDP.BasicContainer).build(), dataset));
        final var res = svc.get(root);
        assertEquals(LDP.BasicContainer, res.getInteractionModel());
        assertFalse(res.getContainer().isPresent());
        assertTrue(res.stream().anyMatch(quad ->
                    Trellis.PreferUserManaged.equals(quad.getGraph()) &&
                    quad.getSubject().equals(root) && quad.getPredicate().equals(DC.title) &&
                    quad.getObject().equals(createLiteralLang("A title", "eng"))));
        assertTrue(res.stream(Trellis.PreferUserManaged).anyMatch(triple ->
                triple.getSubject().equals(root) && triple.getPredicate().equals(DC.title)
                && triple.getObject().equals(createLiteralLang("A title", "eng"))));
    }

    @Test
    void testTouchMethod() {
        final Instant time = svc.get(root).getModified();
        svc.touch(root);
        assertNotEquals(time, svc.get(root).getModified());
    }

    @Test
    void getAclQuads() {
        final Resource res = DBResource.findResource(ds, root, extensions, true);
        assertAll(() -> assertEquals(0L, res.stream(Trellis.PreferAccessControl).count()),
                () -> assertEquals(0L, res.stream(Trellis.PreferUserManaged).count()),
                () -> assertEquals(1L, res.stream(Trellis.PreferServerManaged).count()));
    }

    @Test
    void getFilteredServeManagedQuads() {
        final Resource res = DBResource.findResource(ds, root, extensions, false);
        assertAll(() -> assertEquals(0L, res.stream(Trellis.PreferUserManaged).count()),
                () -> assertEquals(0L, res.stream(Trellis.PreferServerManaged).count()));
    }

    @Test
    void testNonEmptyContainer() {
        final Node iri = createURI("http://example.com/#foo");
        final Node container = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Node child = createURI(container.getURI() + "/" + idService.getSupplier().get());
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, container, RDFS.Nodes.label, createLiteralString("A container"));
        final DatasetGraph childDataset = DatasetGraphFactory.create();
        childDataset.add(Trellis.PreferUserManaged, child, FOAF.primaryTopic.asNode(), iri);
        assertDoesNotThrow(() -> {
            svc.create(builder(container).interactionModel(LDP.BasicContainer).container(root).build(), dataset);
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(container).build(),
                    childDataset);
        });

        final var res = svc.get(container);
        assertEquals(1L, res.stream(LDP.PreferContainment).count());
        assertEquals(of(Quad.create(LDP.PreferContainment, createURI(container.getURI() + "/"),
                        LDP.contains, child)), res.stream(LDP.PreferContainment).findFirst());
        final Metadata containerMetadata = builder(container).interactionModel(LDP.Resource).build();
        assertThrows(StorageConflictException.class, () -> svc.delete(containerMetadata),
                "No exception with a non-empty container!");
        assertDoesNotThrow(() -> svc.delete(builder(child).interactionModel(LDP.Resource)
                .build()), "Error deleting child resource");
        assertDoesNotThrow(() -> svc.delete(builder(container).interactionModel(LDP.Resource)
                .build()), "Error deleting child resource");
    }

    @Test
    void testDeletedContainer() {
        final Node container = createContainer();
        final Node child = createChild(container);
        svc.delete(builder(child).interactionModel(LDP.Resource).build());
        svc.delete(builder(container).interactionModel(LDP.Resource).build());

        final Metadata existing = builder(child).interactionModel(LDP.RDFSource).container(container).build();
        final Metadata other = builder(createURI(container.getURI() + "/other")).interactionModel(LDP.RDFSource)
            .container(container).build();
        final DatasetGraph dataset = DatasetGraphFactory.create();
        assertThrows(StorageConflictException.class, () -> svc.create(other, dataset));
        assertThrows(StorageConflictException.class, () -> svc.replace(existing, dataset));
        assertEquals(MISSING_RESOURCE, svc.get(other.getIdentifier()), "Check that nothing was stored");
        assertEquals(DELETED_RESOURCE, svc.get(child), "Check that the resource is still deleted");
    }

    @Test
    void testContainerDeletedByOtherTransaction() throws Exception {
        final Node container = createContainer();
        final Metadata child = builder(createURI(container.getURI() + "/child")).interactionModel(LDP.RDFSource)
            .container(container).build();
        try (final ExecutorService executor = Executors.newSingleThreadExecutor();
                final Connection conn = ds.getConnection()) {
            conn.setAutoCommit(false);
            DBQueries.update(conn, "UPDATE resource SET deleted = true WHERE subject = ?", container.getURI());
            final Future<?> created = executor.submit(() -> svc.create(child, DatasetGraphFactory.create()));
            assertThrows(TimeoutException.class, () -> created.get(500, MILLISECONDS), "Check that this waits");
            conn.commit();
            final ExecutionException ex = assertThrows(ExecutionException.class, () -> created.get(10, SECONDS));
            assertInstanceOf(StorageConflictException.class, ex.getCause());
        }
        assertEquals(MISSING_RESOURCE, svc.get(child.getIdentifier()), "Check that nothing was stored");
    }

    @Test
    void testCreateWhileDeletingContainer() throws Exception {
        try (final ExecutorService executor = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 100; i++) {
                final Node container = createContainer();
                final CyclicBarrier barrier = new CyclicBarrier(2);
                final Future<Boolean> created = executor.submit(() -> {
                    barrier.await();
                    return succeeds(() -> createChild(container));
                });
                final Future<Boolean> deleted = executor.submit(() -> {
                    barrier.await();
                    return succeeds(() -> svc.delete(builder(container).interactionModel(LDP.Resource).build()));
                });
                assertNotEquals(created.get(10, SECONDS), deleted.get(10, SECONDS), "Check that only one succeeds");
            }
        }
    }

    private static boolean succeeds(final Runnable action) {
        try {
            action.run();
            return true;
        } catch (final StorageConflictException ex) {
            return false;
        }
    }

    private static Node createContainer() {
        final Node container = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        svc.create(builder(container).interactionModel(LDP.BasicContainer).container(root).build(),
                DatasetGraphFactory.create());
        return container;
    }

    private static Node createChild(final Node container) {
        final Node child = createURI(container.getURI() + "/" + idService.getSupplier().get());
        svc.create(builder(child).interactionModel(LDP.RDFSource).container(container).build(),
                DatasetGraphFactory.create());
        return child;
    }

    @Test
    void testExtensionQuads() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "auth#acl");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        final Node extGraph = createURI("http://example.com/TestGraph");
        final Node relation = createURI("http://example.com/Resource");
        dataset.add(extGraph, identifier, DC.relation, relation);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Read);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Write);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Control);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Append);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.agentClass, FOAF.Agent.asNode());
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.accessTo,
                createURI(TRELLIS_DATA_PREFIX + "auth"));

        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset));
        final var res = svc.get(identifier);
        assertAll("Check response triples",
            () -> assertEquals(6L, res.stream(Trellis.PreferAccessControl).count()),
            () -> assertEquals(1L, res.stream(extGraph).count()));
    }

    @Test
    void testReplaceKeepsResourceId() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final String inbox = "http://example.com/inbox";
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, identifier, DC.title, createLiteralString("First"));
        dataset.add(Trellis.PreferUserManaged, identifier, LDP.inbox, createURI(inbox));
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Read);
        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .build(), dataset));
        final long id = getResourceId(identifier);

        final DatasetGraph replacement = DatasetGraphFactory.create();
        replacement.add(Trellis.PreferUserManaged, identifier, DC.title, createLiteralString("Second"));
        assertDoesNotThrow(() -> svc.replace(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .build(), replacement));

        assertEquals(id, getResourceId(identifier), "The resource id changed on replace");
        final var res = svc.get(identifier);
        assertAll("Check that the earlier data was replaced",
            () -> assertEquals(of(Quad.create(Trellis.PreferUserManaged, identifier, DC.title,
                        createLiteralString("Second"))), res.stream(Trellis.PreferUserManaged).findFirst()),
            () -> assertEquals(1L, res.stream(Trellis.PreferUserManaged).count()),
            () -> assertEquals(0L, res.stream(Trellis.PreferAccessControl).count()),
            () -> assertFalse(res.hasMetadata(Trellis.PreferAccessControl)));
    }

    @Test
    void testAuditOrder() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        for (int i = 0; i < 5; i++) {
            final DatasetGraph dataset = DatasetGraphFactory.create();
            dataset.add(Trellis.PreferAudit, identifier, RDFS.Nodes.label, createLiteralString("Event " + i));
            assertDoesNotThrow(() -> svc.add(identifier, dataset));
        }
        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .build(), DatasetGraphFactory.create()));
        assertEquals(List.of("Event 0", "Event 1", "Event 2", "Event 3", "Event 4"),
                svc.get(identifier).stream(Trellis.PreferAudit)
                    .map(quad -> quad.getObject().getLiteralLexicalForm()).toList());
    }

    private static long getResourceId(final Node identifier) {
        return DBQueries.query(ds, "SELECT id FROM resource WHERE subject = ?", rs -> rs.getLong(1),
                identifier.getURI()).get(0);
    }

    @Test
    void testAuthQuads() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "auth#acl");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Read);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Write);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Control);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Append);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.agentClass, FOAF.Agent.asNode());
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.accessTo,
                createURI(TRELLIS_DATA_PREFIX + "auth"));

        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .metadataGraphNames(singleton(Trellis.PreferAccessControl)).build(), dataset));
        final var res = svc.get(identifier);
        assertTrue(res.hasMetadata(Trellis.PreferAccessControl));
        assertTrue(res.getMetadataGraphNames().contains(Trellis.PreferAccessControl));
        assertEquals(6L, res.stream(Trellis.PreferAccessControl).count());
    }

    @Test
    void testDirectContainer() {
        final Node member = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Node dc = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Node child = createURI(dc.getURI() + "/" + idService.getSupplier().get());
        final DatasetGraph dcDataset = DatasetGraphFactory.create();
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.hasMemberRelation, LDP.member);
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.membershipResource, member);
        assertDoesNotThrow(() -> {
            svc.create(builder(dc).interactionModel(LDP.DirectContainer).container(root)
                    .memberRelation(LDP.member).membershipResource(member).build(), dcDataset);
            svc.create(builder(member).interactionModel(LDP.RDFSource).container(root).build(),
                    DatasetGraphFactory.create());
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(dc).build(),
                    DatasetGraphFactory.create());
        });

        final var res = svc.get(member);
        assertEquals(1L, res.stream(LDP.PreferMembership).count());
        assertEquals(of(Quad.create(LDP.PreferMembership, member, LDP.member, child)),
                res.stream(LDP.PreferMembership).findFirst());
    }

    @Test
    void testDirectContainerInverse() {
        final Node dc = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Node child = createURI(dc.getURI() + "/" + idService.getSupplier().get());
        final Node member = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final DatasetGraph dcDataset = DatasetGraphFactory.create();
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.isMemberOfRelation, DC.isPartOf);
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.membershipResource, member);
        assertDoesNotThrow(() -> {
            svc.create(builder(dc).interactionModel(LDP.DirectContainer).container(root)
                    .memberOfRelation(DC.isPartOf).membershipResource(member).build(), dcDataset);
            svc.create(builder(member).interactionModel(LDP.Container).container(root).build(),
                    DatasetGraphFactory.create());
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(dc).build(),
                    DatasetGraphFactory.create());
        });

        final var res = svc.get(child);
        assertEquals(1L, res.stream(LDP.PreferMembership).count());
        assertEquals(of(Quad.create(LDP.PreferMembership, child, DC.isPartOf, member)),
                res.stream(LDP.PreferMembership).findFirst());
    }

    @Test
    void testDirectContainerInverseWithoutMembershipResource() {
        final Node dc = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Node child = createURI(dc.getURI() + "/" + idService.getSupplier().get());
        final DatasetGraph dcDataset = DatasetGraphFactory.create();
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.isMemberOfRelation, DC.isPartOf);
        assertDoesNotThrow(() -> {
            svc.create(builder(dc).interactionModel(LDP.DirectContainer).container(root)
                    .memberOfRelation(DC.isPartOf).build(), dcDataset);
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(dc).build(),
                    DatasetGraphFactory.create());
        });

        final var res = svc.get(child);
        assertEquals(0L, res.stream(LDP.PreferMembership).count());
    }

    @Test
    void testIndirectContainer() {
        final Node iri = createURI("http://example.com/#foo");
        final Node member = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Node ic = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Node child = createURI(ic.getURI() + "/" + idService.getSupplier().get());
        final DatasetGraph icDataset = DatasetGraphFactory.create();
        icDataset.add(Trellis.PreferUserManaged, ic, LDP.membershipResource, member);
        icDataset.add(Trellis.PreferUserManaged, ic, LDP.hasMemberRelation, LDP.member);
        icDataset.add(Trellis.PreferUserManaged, ic, LDP.insertedContentRelation, FOAF.primaryTopic.asNode());
        final DatasetGraph childDataset = DatasetGraphFactory.create();
        childDataset.add(Trellis.PreferUserManaged, child, FOAF.primaryTopic.asNode(), iri);
        assertDoesNotThrow(() -> {
            svc.create(builder(ic).interactionModel(LDP.IndirectContainer).container(root)
                    .membershipResource(member).memberRelation(LDP.member)
                    .insertedContentRelation(FOAF.primaryTopic.asNode()).build(), icDataset);
            svc.create(builder(member).interactionModel(LDP.RDFSource).container(root).build(),
                    DatasetGraphFactory.create());
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(ic).build(),
                    childDataset);
        });

        final var res = svc.get(member);
        assertEquals(1L, res.stream(LDP.PreferMembership).count());
        assertEquals(of(Quad.create(LDP.PreferMembership, member, LDP.member, iri)),
                res.stream(LDP.PreferMembership).findFirst());
    }

    @Test
    void testEmptyAudit() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());

        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root).build(),
                    DatasetGraphFactory.create()));
        assertDoesNotThrow(() -> svc.add(identifier, DatasetGraphFactory.create()));
        assertEquals(0L, svc.get(identifier).stream(Trellis.PreferAudit).count());
    }

    @Test
    void testLinkPredicatesAreUserData() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "extras");
        final String inbox = "http://example.com/inbox";
        final String annotations = "http://example.com/annotations";
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, identifier, LDP.inbox, createURI(inbox));
        dataset.add(Trellis.PreferUserManaged, identifier, OA.annotationService.asNode(), createURI(annotations));
        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset));
        assertTrue(svc.get(identifier).stream(Trellis.PreferUserManaged).anyMatch(triple ->
                    triple.getSubject().equals(identifier) && triple.getPredicate().equals(LDP.inbox) &&
                    triple.getObject().equals(createURI(inbox))));
        // ldp:inbox and oa:annotationService are stored as ordinary user data, with no server-managed copy
        final var res = DBResource.findResource(ds, identifier, extensions, true);
        assertEquals(2L, res.stream(Trellis.PreferUserManaged).count());
        assertEquals(1L, res.stream(Trellis.PreferServerManaged).count());
    }

    @Test
    void testAddErrorCondition() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, createLiteralString("Invalid quad"));
        assertThrows(TrellisRuntimeException.class, () -> svc.add(identifier, dataset));
    }

    @Test
    void testCreateErrorCondition() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        final Metadata metadata = builder(identifier).interactionModel(LDP.RDFSource).build();
        assertThrows(TrellisRuntimeException.class, () -> svc.create(metadata, null));
    }

    @Test
    void testTouchErrorCondition() throws SQLException {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        final DataSource mockDataSource = mock(DataSource.class);
        doThrow(RuntimeException.class).when(mockDataSource).getConnection();

        final DBResourceService svc2 = new DBResourceService();
        svc2.ds = mockDataSource;
        svc2.batchSize = 100;
        svc2.idService = idService;
        svc2.extensionConfig = Optional.empty();
        assertThrows(TrellisRuntimeException.class, () -> svc2.touch(identifier));
    }

    @Test
    void testCreateErrorCondition2() throws SQLException {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        final DataSource mockDataSource = mock(DataSource.class);
        doThrow(RuntimeException.class).when(mockDataSource).getConnection();

        final DBResourceService svc2 = new DBResourceService();
        svc2.ds = mockDataSource;
        svc2.batchSize = 100;
        svc2.idService = idService;
        svc2.extensionConfig = Optional.empty();
        svc2.init();
        final Metadata metadata = builder(identifier).interactionModel(LDP.Container).build();
        assertThrows(TrellisRuntimeException.class, () -> svc2.create(metadata, dataset));
    }

    @Test
    void testAdjustIdentifier() {
        final String identifier = TRELLIS_DATA_PREFIX + "resource";
        assertEquals(identifier + "/", DBResource.adjustIdentifier(identifier, LDP.Container.getURI()));
        assertEquals(identifier + "/", DBResource.adjustIdentifier(identifier + "/", LDP.Container.getURI()));
        assertEquals(identifier, DBResource.adjustIdentifier(identifier, LDP.RDFSource.getURI()));
    }

    @Test
    void testBuildExtensionMap() {
        final Map<String, Node> extensions = DBResourceService.buildExtensionMap(
                new String[]{"foo=http://example.com/Foo", "bar=http://example.com/Bar"});
        assertEquals(2, extensions.size());
        assertEquals(createURI("http://example.com/Foo"), extensions.get("foo"));
        assertEquals(createURI("http://example.com/Bar"), extensions.get("bar"));
    }

    @Test
    void testBuildExtensionMapOddities() {
        final Map<String, Node> extensions = DBResourceService.buildExtensionMap(
                new String[]{"foo", " ", "bar=http://example.com/Bar", "baz = ", "= baz "});
        assertEquals(1, extensions.size());
        assertEquals(createURI("http://example.com/Bar"), extensions.get("bar"));
    }

    @Test
    void testSerializationError() {
        final Graph mockGraph = mock(Graph.class, inv -> {
            throw new IOException("Expected");
        });
        assertThrows(UncheckedIOException.class, () -> DBResourceService.serializeGraph(mockGraph));
    }

    static DBResourceService buildResourceService(final DataSource datasource) {
        final DBResourceService svc = new DBResourceService();
        svc.ds = datasource;
        svc.extensionConfig = Optional.of(new String[]{
            "acl=http://www.trellisldp.org/ns/trellis#PreferAccessControl",
            "test=http://example.com/TestGraph"});
        svc.batchSize = 1000;
        svc.includeLdpType = true;
        svc.supportDirectContainment = true;
        svc.supportIndirectContainment = true;
        svc.idService = idService;
        svc.init();
        return svc;
    }
}

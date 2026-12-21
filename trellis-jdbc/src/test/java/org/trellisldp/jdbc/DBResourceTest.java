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
import static java.util.function.Predicate.isEqual;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.trellisldp.api.Metadata.builder;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.vocabulary.RDF.type;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.sql.DataSource;

import org.apache.commons.rdf.api.Dataset;
import org.apache.commons.rdf.api.Graph;
import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.Literal;
import org.apache.commons.rdf.api.RDF;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.DefaultIdentifierService;
import org.trellisldp.api.IdentifierService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.RDFFactory;
import org.trellisldp.api.Resource;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.FOAF;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.OA;
import org.trellisldp.vocabulary.RDFS;
import org.trellisldp.vocabulary.Trellis;

/**
 * ResourceService tests.
 */
@DisabledOnOs(WINDOWS)
class DBResourceTest {

    private static final RDF rdf = RDFFactory.getInstance();

    private static final IdentifierService idService = new DefaultIdentifierService();

    private static final IRI root = rdf.createIRI(TRELLIS_DATA_PREFIX);
    private static final Map<String, IRI> extensions = singletonMap("acl", Trellis.PreferAccessControl);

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
                    rdf.createIRI(TRELLIS_DATA_PREFIX + "other"), extensions, false),
                "Check for non-existent resource");
    }

    @Test
    void testMetadata() {
        final Resource res = DBResource.findResource(ds, root, extensions, false);
        assertFalse(res.hasMetadata(Trellis.PreferAccessControl));
        assertFalse(res.hasMetadata(rdf.createIRI("http://example.com/Extension")));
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
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "binary");
        final IRI binaryIri = rdf.createIRI("http://example.com/resource");
        final Dataset dataset = rdf.createDataset();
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
        final Dataset dataset = rdf.createDataset();
        dataset.add(Trellis.PreferUserManaged, root, DC.title, rdf.createLiteral("A title", "eng"));
        assertDoesNotThrow(() -> svc.replace(builder(root).interactionModel(LDP.BasicContainer).build(), dataset));
        final var res = svc.get(root);
        assertEquals(LDP.BasicContainer, res.getInteractionModel());
        assertFalse(res.getContainer().isPresent());
        assertTrue(res.stream().anyMatch(quad ->
                    quad.getGraphName().filter(isEqual(Trellis.PreferUserManaged)).isPresent() &&
                    quad.getSubject().equals(root) && quad.getPredicate().equals(DC.title) &&
                    quad.getObject().equals(rdf.createLiteral("A title", "eng"))));
        assertTrue(res.stream(Trellis.PreferUserManaged).anyMatch(triple ->
                triple.getSubject().equals(root) && triple.getPredicate().equals(DC.title)
                && triple.getObject().equals(rdf.createLiteral("A title", "eng"))));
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
        final IRI iri = rdf.createIRI("http://example.com/#foo");
        final IRI container = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final IRI child = rdf.createIRI(container.getIRIString() + "/" + idService.getSupplier().get());
        final Dataset dataset = rdf.createDataset();
        dataset.add(Trellis.PreferUserManaged, container, RDFS.label, rdf.createLiteral("A container"));
        final Dataset childDataset = rdf.createDataset();
        childDataset.add(Trellis.PreferUserManaged, child, FOAF.primaryTopic, iri);
        assertDoesNotThrow(() -> {
            svc.create(builder(container).interactionModel(LDP.BasicContainer).container(root).build(), dataset);
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(container).build(),
                    childDataset);
        });

        final var res = svc.get(container);
        assertEquals(1L, res.stream(LDP.PreferContainment).count());
        assertEquals(of(rdf.createQuad(LDP.PreferContainment, rdf.createIRI(container.getIRIString() + "/"),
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
    void testExtensionQuads() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "auth#acl");
        final Dataset dataset = rdf.createDataset();
        final IRI extGraph = rdf.createIRI("http://example.com/TestGraph");
        final IRI relation = rdf.createIRI("http://example.com/Resource");
        dataset.add(extGraph, identifier, DC.relation, relation);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Read);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Write);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Control);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Append);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.agentClass, FOAF.Agent);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.accessTo,
                rdf.createIRI(TRELLIS_DATA_PREFIX + "auth"));

        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset));
        final var res = svc.get(identifier);
        assertAll("Check response triples",
            () -> assertEquals(6L, res.stream(Trellis.PreferAccessControl).count()),
            () -> assertEquals(1L, res.stream(extGraph).count()));
    }

    @Test
    void testReplaceKeepsResourceId() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final String inbox = "http://example.com/inbox";
        final Dataset dataset = rdf.createDataset();
        dataset.add(Trellis.PreferUserManaged, identifier, DC.title, rdf.createLiteral("First"));
        dataset.add(Trellis.PreferUserManaged, identifier, LDP.inbox, rdf.createIRI(inbox));
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Read);
        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .build(), dataset));
        final long id = getResourceId(identifier);

        final Dataset replacement = rdf.createDataset();
        replacement.add(Trellis.PreferUserManaged, identifier, DC.title, rdf.createLiteral("Second"));
        assertDoesNotThrow(() -> svc.replace(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .build(), replacement));

        assertEquals(id, getResourceId(identifier), "The resource id changed on replace");
        final var res = svc.get(identifier);
        assertAll("Check that the earlier data was replaced",
            () -> assertEquals(of(rdf.createQuad(Trellis.PreferUserManaged, identifier, DC.title,
                        rdf.createLiteral("Second"))), res.stream(Trellis.PreferUserManaged).findFirst()),
            () -> assertEquals(1L, res.stream(Trellis.PreferUserManaged).count()),
            () -> assertEquals(0L, res.stream(Trellis.PreferAccessControl).count()),
            () -> assertFalse(res.hasMetadata(Trellis.PreferAccessControl)));
    }

    @Test
    void testAuditOrder() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        for (int i = 0; i < 5; i++) {
            final Dataset dataset = rdf.createDataset();
            dataset.add(Trellis.PreferAudit, identifier, RDFS.label, rdf.createLiteral("Event " + i));
            assertDoesNotThrow(() -> svc.add(identifier, dataset));
        }
        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .build(), rdf.createDataset()));
        assertEquals(List.of("Event 0", "Event 1", "Event 2", "Event 3", "Event 4"),
                svc.get(identifier).stream(Trellis.PreferAudit)
                    .map(quad -> ((Literal) quad.getObject()).getLexicalForm()).toList());
    }

    private static long getResourceId(final IRI identifier) {
        return DBQueries.query(ds, "SELECT id FROM resource WHERE subject = ?", rs -> rs.getLong(1),
                identifier.getIRIString()).get(0);
    }

    @Test
    void testAuthQuads() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "auth#acl");
        final Dataset dataset = rdf.createDataset();
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Read);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Write);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Control);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Append);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.agentClass, FOAF.Agent);
        dataset.add(Trellis.PreferAccessControl, identifier, ACL.accessTo,
                rdf.createIRI(TRELLIS_DATA_PREFIX + "auth"));

        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .metadataGraphNames(singleton(Trellis.PreferAccessControl)).build(), dataset));
        final var res = svc.get(identifier);
        assertTrue(res.hasMetadata(Trellis.PreferAccessControl));
        assertTrue(res.getMetadataGraphNames().contains(Trellis.PreferAccessControl));
        assertEquals(6L, res.stream(Trellis.PreferAccessControl).count());
    }

    @Test
    void testDirectContainer() {
        final IRI member = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final IRI dc = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final IRI child = rdf.createIRI(dc.getIRIString() + "/" + idService.getSupplier().get());
        final Dataset dcDataset = rdf.createDataset();
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.hasMemberRelation, LDP.member);
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.membershipResource, member);
        assertDoesNotThrow(() -> {
            svc.create(builder(dc).interactionModel(LDP.DirectContainer).container(root)
                    .memberRelation(LDP.member).membershipResource(member).build(), dcDataset);
            svc.create(builder(member).interactionModel(LDP.RDFSource).container(root).build(),
                    rdf.createDataset());
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(dc).build(),
                    rdf.createDataset());
        });

        final var res = svc.get(member);
        assertEquals(1L, res.stream(LDP.PreferMembership).count());
        assertEquals(of(rdf.createQuad(LDP.PreferMembership, member, LDP.member, child)),
                res.stream(LDP.PreferMembership).findFirst());
    }

    @Test
    void testDirectContainerInverse() {
        final IRI dc = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final IRI child = rdf.createIRI(dc.getIRIString() + "/" + idService.getSupplier().get());
        final IRI member = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final Dataset dcDataset = rdf.createDataset();
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.isMemberOfRelation, DC.isPartOf);
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.membershipResource, member);
        assertDoesNotThrow(() -> {
            svc.create(builder(dc).interactionModel(LDP.DirectContainer).container(root)
                    .memberOfRelation(DC.isPartOf).membershipResource(member).build(), dcDataset);
            svc.create(builder(member).interactionModel(LDP.Container).container(root).build(),
                    rdf.createDataset());
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(dc).build(),
                    rdf.createDataset());
        });

        final var res = svc.get(child);
        assertEquals(1L, res.stream(LDP.PreferMembership).count());
        assertEquals(of(rdf.createQuad(LDP.PreferMembership, child, DC.isPartOf, member)),
                res.stream(LDP.PreferMembership).findFirst());
    }

    @Test
    void testDirectContainerInverseWithoutMembershipResource() {
        final IRI dc = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final IRI child = rdf.createIRI(dc.getIRIString() + "/" + idService.getSupplier().get());
        final Dataset dcDataset = rdf.createDataset();
        dcDataset.add(Trellis.PreferUserManaged, dc, LDP.isMemberOfRelation, DC.isPartOf);
        assertDoesNotThrow(() -> {
            svc.create(builder(dc).interactionModel(LDP.DirectContainer).container(root)
                    .memberOfRelation(DC.isPartOf).build(), dcDataset);
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(dc).build(),
                    rdf.createDataset());
        });

        final var res = svc.get(child);
        assertEquals(0L, res.stream(LDP.PreferMembership).count());
    }

    @Test
    void testIndirectContainer() {
        final IRI iri = rdf.createIRI("http://example.com/#foo");
        final IRI member = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final IRI ic = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());
        final IRI child = rdf.createIRI(ic.getIRIString() + "/" + idService.getSupplier().get());
        final Dataset icDataset = rdf.createDataset();
        icDataset.add(Trellis.PreferUserManaged, ic, LDP.membershipResource, member);
        icDataset.add(Trellis.PreferUserManaged, ic, LDP.hasMemberRelation, LDP.member);
        icDataset.add(Trellis.PreferUserManaged, ic, LDP.insertedContentRelation, FOAF.primaryTopic);
        final Dataset childDataset = rdf.createDataset();
        childDataset.add(Trellis.PreferUserManaged, child, FOAF.primaryTopic, iri);
        assertDoesNotThrow(() -> {
            svc.create(builder(ic).interactionModel(LDP.IndirectContainer).container(root)
                    .membershipResource(member).memberRelation(LDP.member)
                    .insertedContentRelation(FOAF.primaryTopic).build(), icDataset);
            svc.create(builder(member).interactionModel(LDP.RDFSource).container(root).build(),
                    rdf.createDataset());
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(ic).build(),
                    childDataset);
        });

        final var res = svc.get(member);
        assertEquals(1L, res.stream(LDP.PreferMembership).count());
        assertEquals(of(rdf.createQuad(LDP.PreferMembership, member, LDP.member, iri)),
                res.stream(LDP.PreferMembership).findFirst());
    }

    @Test
    void testEmptyAudit() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + idService.getSupplier().get());

        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root).build(),
                    rdf.createDataset()));
        assertDoesNotThrow(() -> svc.add(identifier, rdf.createDataset()));
        assertEquals(0L, svc.get(identifier).stream(Trellis.PreferAudit).count());
    }

    @Test
    void testLinkPredicatesAreUserData() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "extras");
        final String inbox = "http://example.com/inbox";
        final String annotations = "http://example.com/annotations";
        final Dataset dataset = rdf.createDataset();
        dataset.add(Trellis.PreferUserManaged, identifier, LDP.inbox, rdf.createIRI(inbox));
        dataset.add(Trellis.PreferUserManaged, identifier, OA.annotationService, rdf.createIRI(annotations));
        assertDoesNotThrow(() -> svc.create(builder(identifier).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset));
        assertTrue(svc.get(identifier).stream(Trellis.PreferUserManaged).anyMatch(triple ->
                    triple.getSubject().equals(identifier) && triple.getPredicate().equals(LDP.inbox) &&
                    triple.getObject().equals(rdf.createIRI(inbox))));
        // ldp:inbox and oa:annotationService are stored as ordinary user data, with no server-managed copy
        final var res = DBResource.findResource(ds, identifier, extensions, true);
        assertEquals(2L, res.stream(Trellis.PreferUserManaged).count());
        assertEquals(1L, res.stream(Trellis.PreferServerManaged).count());
    }

    @Test
    void testAddErrorCondition() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "resource");
        final Dataset dataset = rdf.createDataset();
        dataset.add(Trellis.PreferAudit, rdf.createBlankNode(), type, rdf.createLiteral("Invalid quad"));
        assertThrows(TrellisRuntimeException.class, () -> svc.add(identifier, dataset));
    }

    @Test
    void testCreateErrorCondition() {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "resource");
        final Metadata metadata = builder(identifier).interactionModel(LDP.RDFSource).build();
        assertThrows(TrellisRuntimeException.class, () -> svc.create(metadata, null));
    }

    @Test
    void testTouchErrorCondition() throws SQLException {
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "resource");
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
        final IRI identifier = rdf.createIRI(TRELLIS_DATA_PREFIX + "resource");
        final Dataset dataset = rdf.createDataset();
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
        assertEquals(identifier + "/", DBResource.adjustIdentifier(identifier, LDP.Container.getIRIString()));
        assertEquals(identifier + "/", DBResource.adjustIdentifier(identifier + "/", LDP.Container.getIRIString()));
        assertEquals(identifier, DBResource.adjustIdentifier(identifier, LDP.RDFSource.getIRIString()));
    }

    @Test
    void testBuildExtensionMap() {
        final Map<String, IRI> extensions = DBResourceService.buildExtensionMap(
                new String[]{"foo=http://example.com/Foo", "bar=http://example.com/Bar"});
        assertEquals(2, extensions.size());
        assertEquals(rdf.createIRI("http://example.com/Foo"), extensions.get("foo"));
        assertEquals(rdf.createIRI("http://example.com/Bar"), extensions.get("bar"));
    }

    @Test
    void testBuildExtensionMapOddities() {
        final Map<String, IRI> extensions = DBResourceService.buildExtensionMap(
                new String[]{"foo", " ", "bar=http://example.com/Bar", "baz = ", "= baz "});
        assertEquals(1, extensions.size());
        assertEquals(rdf.createIRI("http://example.com/Bar"), extensions.get("bar"));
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

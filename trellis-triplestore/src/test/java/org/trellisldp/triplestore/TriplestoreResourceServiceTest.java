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
package org.trellisldp.triplestore;

import static java.time.Instant.now;
import static java.util.Optional.of;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.function.Predicate.isEqual;
import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralLang;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.query.DatasetFactory.wrap;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.awaitility.Awaitility.await;
import static org.awaitility.Awaitility.setDefaultPollInterval;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Metadata.builder;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import java.io.File;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.query.Query;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.rdflink.RDFConnectionAdapter;
import org.apache.jena.rdflink.RDFLinkDataset;
import org.apache.jena.rdflink.RDFLinkHTTP;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.syntax.ElementGroup;
import org.apache.jena.sparql.syntax.ElementSubQuery;
import org.apache.jena.update.UpdateFactory;
import org.apache.jena.update.UpdateRequest;
import org.apache.jena.vocabulary.RDFS;
import org.apache.jena.vocabulary.SKOS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.DefaultIdentifierService;
import org.trellisldp.api.IdentifierService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.PROV;
import org.trellisldp.vocabulary.Trellis;

/**
 * Test the TriplestoreResourceService class.
 */
@ExtendWith(MockitoExtension.class)
class TriplestoreResourceServiceTest {

    private static final Node root = createURI(TRELLIS_DATA_PREFIX);
    private static final Node resource = createURI(TRELLIS_DATA_PREFIX + "resource");
    private static final Node resource2 = createURI(TRELLIS_DATA_PREFIX + "resource2");
    private static final Node members = createURI(TRELLIS_DATA_PREFIX + "members");
    private static final Node child = createURI(TRELLIS_DATA_PREFIX + "resource/child");
    private static final Node child2 = createURI(TRELLIS_DATA_PREFIX + "resource2/child");

    static {
        setDefaultPollInterval(100L, MILLISECONDS);
    }

    @Mock
    private RDFConnection mockRdfConnection;

    private RDFConnection memRdfConnection = TriplestoreResourceService.buildRDFConnection(null);
    private IdentifierService idService = new DefaultIdentifierService();

    @Test
    void testIdentifierService() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = memRdfConnection;
        svc.idService = idService;
        svc.initialize();
        assertNotEquals(svc.generateIdentifier(), svc.generateIdentifier(), "Not unique identifiers!");
        assertNotEquals(svc.generateIdentifier(), svc.generateIdentifier(), "Not unique identifiers!");
    }

    @Test
    void testResourceNotFound() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = memRdfConnection;
        svc.idService = idService;
        svc.initialize();
        assertEquals(MISSING_RESOURCE, svc.get(createURI(TRELLIS_DATA_PREFIX + "missing")),
                "Not a missing resource!");
    }

    @Test
    void testInitializeRoot() {
        final Instant early = now();
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = memRdfConnection;
        svc.idService = idService;
        svc.initialize();

        final Resource res = svc.get(root);
        assertAll("Check resource", checkResource(res, root, LDP.BasicContainer, early));
        assertAll("Check resource stream", checkResourceStream(res, 0L, 5L, 0L, 0L, 0L));
    }

    @Test
    void testInitializeRoot2() {
        final Instant early = now();
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferServerManaged, root, type, LDP.BasicContainer);
        dataset.add(Trellis.PreferServerManaged, root, DC.modified,
                createLiteralDT(early.toString(), XSDDatatype.XSDdateTime));

        final RDFConnection rdfConnection = RDFConnection.connect(wrap(dataset));
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = rdfConnection;
        svc.idService = idService;
        svc.initialize();

        final Resource res = svc.get(root);
        assertAll("Check resource", checkResource(res, root, LDP.BasicContainer, early));
        assertAll("Check resource stream", checkResourceStream(res, 0L, 0L, 0L, 0L, 0L));
    }

    @Test
    void testUpdateRoot() {
        final Instant early = now();
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final Resource res1 = svc.get(root);
        assertAll("Check resource", checkResource(res1, root, LDP.BasicContainer, early));
        assertAll("Check resource stream", checkResourceStream(res1, 0L, 5L, 0L, 0L, 0L));

        final DatasetGraph data = DatasetGraphFactory.create();
        svc.get(root).stream().filter(q -> !Trellis.PreferServerManaged.equals(q.getGraph()))
                        .filter(q -> !q.getPredicate().equals(type) && !q.getObject().equals(LDP.BasicContainer))
                        .forEach(data::add);
        data.add(Trellis.PreferUserManaged, root, RDFS.Nodes.label, createLiteralString("Resource Label"));
        data.add(Trellis.PreferUserManaged, root, RDFS.Nodes.seeAlso, createURI("http://example.com"));
        data.add(Trellis.PreferUserManaged, root, LDP.inbox, createURI("http://ldn.example.com/"));
        data.add(Trellis.PreferUserManaged, root, type, createLiteralString("Some weird type"));
        data.add(Trellis.PreferAudit, createBlankNode(), type, AS.Update);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> svc.replace(builder(root).interactionModel(LDP.BasicContainer).build(), data),
                "Unsuccessful replace operation!");
        final Resource res2 = svc.get(root);
        assertAll("Check resource", checkResource(res2, root, LDP.BasicContainer, later));
        assertAll("Check resource stream", checkResourceStream(res2, 4L, 5L, 1L, 0L, 0L));
    }

    @Test
    void testRDFConnectionError() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = mockRdfConnection;
        svc.idService = idService;
        svc.initialize();
        doThrow(new RuntimeException("Expected exception")).when(mockRdfConnection).update(any(UpdateRequest.class));
        doThrow(new RuntimeException("Expected exception")).when(mockRdfConnection)
            .loadDataset(any(org.apache.jena.query.Dataset.class));

        final Metadata metadata = builder(resource).interactionModel(LDP.RDFSource).container(root).build();
        final DatasetGraph dataset = DatasetGraphFactory.create();
        assertThrows(TrellisRuntimeException.class, () -> svc.create(metadata, dataset),
                "No (create) exception with dropped backend connection!");
        assertThrows(TrellisRuntimeException.class, () -> svc.add(resource, dataset),
                "No (add) exception with dropped backend connection!");
        assertThrows(TrellisRuntimeException.class, () -> svc.delete(metadata),
                "No (delete) exception with dropped backend connection!");
        assertThrows(TrellisRuntimeException.class, () -> svc.touch(resource),
                "No (touch) exception with dropped backend connection!");
    }

    @Test
    void testMemberDetailsAreOnlyReadForOnePage() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = mockRdfConnection;
        svc.getMembers(root, resource, 10);

        final ArgumentCaptor<Query> captor = ArgumentCaptor.forClass(Query.class);
        verify(mockRdfConnection).querySelect(captor.capture(), any());
        final ElementGroup pattern = assertInstanceOf(ElementGroup.class, captor.getValue().getQueryPattern());
        final Query page = assertInstanceOf(ElementSubQuery.class, pattern.get(0)).getQuery();
        assertEquals(10L, page.getLimit(), "Check that the limit is in the subquery");
        assertTrue(page.toString().contains(DC.isPartOf.getURI()), "Check that the subquery finds the members");
        assertFalse(page.toString().contains(DC.modified.getURI()), "Check that the subquery reads no details");
    }

    @Test
    void testPutLdpRs() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        final Node bnode = createBlankNode();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("title"));
        dataset.add(Trellis.PreferAudit, resource, PROV.wasGeneratedBy, bnode);
        dataset.add(Trellis.PreferAudit, bnode, type, PROV.Activity);
        dataset.add(Trellis.PreferAudit, bnode, type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.RDFSource).container(root).build(), dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.RDFSource, 1L, 3L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
    }

    @Test
    void testPutLdpRsWithoutBaseUrl() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("title"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.RDFSource).container(root).build(), dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.RDFSource, 1L, 1L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
    }

    @Test
    void testPutLdpNr() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final Node binaryIdentifier = createURI("foo:binary");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        final BinaryMetadata binary = BinaryMetadata.builder(binaryIdentifier).mimeType("text/plain").build();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("title"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.NonRDFSource).container(root).binary(binary).build(),
                    dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.NonRDFSource, 1L, 1L, 0L).accept(svc.get(resource));
        assertAll("Check binary", checkBinary(svc.get(resource), binaryIdentifier, "text/plain"));
        checkRoot(later, 1L).accept(svc.get(root));

        final Node resource3 = createURI(TRELLIS_DATA_PREFIX + "resource/notachild");
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, resource3, DC.title, createLiteralString("title"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() ->
                svc.create(builder(resource3).interactionModel(LDP.RDFSource).build(), dataset),
                        "Unsuccessful create operation!");

        final var res = svc.get(resource3);
        assertAll("Check resource", checkResource(res, resource3, LDP.RDFSource, evenLater));
        assertAll("Check resource stream", checkResourceStream(res, 1L, 0L, 1L, 0L, 0L));
        assertFalse(res.getBinaryMetadata().isPresent(), "Unexpected binary metadata!");
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(evenLater).accept(svc.get(root));
        assertFalse(svc.get(root).getBinaryMetadata().isPresent(), "unexpected binary metadata!");
        checkResource(later, LDP.NonRDFSource, 1L, 1L, 0L).accept(svc.get(resource));
        checkPredates(evenLater).accept(svc.get(resource));
    }

    @Test
    void testPutLdpC() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        final Node bnode = createBlankNode();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("resource"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.alternative, createLiteralString("alt title"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description, createLiteralString("description"));
        dataset.add(Trellis.PreferAudit, resource, PROV.wasGeneratedBy, bnode);
        dataset.add(Trellis.PreferAudit, bnode, type, PROV.Activity);
        dataset.add(Trellis.PreferAudit, bnode, type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.Container).container(root).build(), dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.Container, 3L, 3L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add a child resource
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, DC.title, createLiteralString("child"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(), dataset);
            svc.touch(resource);
        }, "Unsuccessful create operation!");

        checkChild(evenLater, 1L, 1L).accept(svc.get(child));
        checkResource(evenLater, LDP.Container, 3L, 3L, 1L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(evenLater).accept(svc.get(root));

        // Now update that child resource
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, DC.description, createLiteralString("a description"));
        dataset.add(Trellis.PreferUserManaged, child, RDFS.Nodes.label, createLiteralString("other title"));
        dataset.add(Trellis.PreferUserManaged, child, RDFS.Nodes.seeAlso, createURI("http://example.com"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Update);

        final Instant evenLater2 = meanwhile();

        assertDoesNotThrow(() -> svc.replace(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset),
                "Unsuccessful create operation!");
        checkChild(evenLater2, 3L, 2L).accept(svc.get(child));
        checkResource(evenLater, LDP.Container, 3L, 3L, 1L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(evenLater2).accept(svc.get(root));
        checkPredates(evenLater2).accept(svc.get(resource));
    }

    @Test
    void testAddAuditTriples() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final DatasetGraph dataset1 = DatasetGraphFactory.create();
        final DatasetGraph dataset2 = DatasetGraphFactory.create();
        final Node bnode = createBlankNode();
        dataset1.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("resource"));
        dataset1.add(Trellis.PreferUserManaged, resource, DC.alternative, createLiteralString("alt title"));
        dataset2.add(Trellis.PreferAudit, resource, PROV.wasGeneratedBy, bnode);
        dataset2.add(Trellis.PreferAudit, bnode, type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.Container).container(root).build(), dataset1);
            svc.add(resource, dataset2);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.Container, 2L, 2L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
    }

    @Test
    void testPutDeleteLdpC() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.idService = idService;
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("resource title"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description, createLiteralString("resource description"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.Container).container(root).build(), dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.Container, 2L, 1L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add a child resource
        dataset.clear();
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);
        dataset.add(Trellis.PreferUserManaged, child, DC.title, createLiteralString("child"));
        dataset.add(Trellis.PreferUserManaged, child, DC.description, createLiteralString("nested resource"));

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(), dataset);
            svc.touch(resource);
        }, "Unsuccessful create operation!");

        checkChild(evenLater, 2L, 1L).accept(svc.get(child));
        checkResource(evenLater, LDP.Container, 2L, 1L, 1L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(evenLater).accept(svc.get(root));

        // Now delete the child resource
        final Node bnode = createBlankNode();
        dataset.clear();
        dataset.add(Trellis.PreferAudit, bnode, type, AS.Delete);
        dataset.add(Trellis.PreferAudit, bnode, type, PROV.Activity);
        dataset.add(Trellis.PreferServerManaged, child, type, LDP.Resource);

        final Instant preDelete = meanwhile();

        assertDoesNotThrow(() -> {
            svc.delete(builder(child).interactionModel(LDP.RDFSource).container(resource).build());
            svc.touch(resource);
        }, "Unsuccessful delete operation!");

        assertEquals(DELETED_RESOURCE, svc.get(child), "Incorrect resource object!");
        checkResource(preDelete, LDP.Container, 2L, 1L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(preDelete).accept(svc.get(root));
    }

    @Test
    void testDeleteNonEmptyContainer() {
        final TriplestoreResourceService svc = buildService(memRdfConnection);
        createResource(svc, resource, LDP.Container, root);
        createResource(svc, child, LDP.RDFSource, resource);

        final Metadata metadata = builder(resource).interactionModel(LDP.Container).container(root).build();
        assertThrows(StorageConflictException.class, () -> svc.delete(metadata), "Deleted a container with a member!");
        final Resource res = svc.get(resource);
        assertEquals(LDP.Container, res.getInteractionModel(), "Check that the container was not changed");
        assertEquals(of(root), res.getContainer(), "Check that the container still has a parent");
        assertEquals(1L, res.stream(Trellis.PreferUserManaged).count(), "Check that the description was not changed");

        svc.delete(builder(child).interactionModel(LDP.RDFSource).container(resource).build());
        svc.delete(metadata);
        assertEquals(DELETED_RESOURCE, svc.get(resource), "Check that an empty container can be deleted");
        svc.delete(metadata);
        assertEquals(DELETED_RESOURCE, svc.get(resource), "Check that a second deletion has no effect");
    }

    @Test
    void testCreateInDeletedContainer() {
        final TriplestoreResourceService svc = buildService(memRdfConnection);
        createResource(svc, resource, LDP.Container, root);
        svc.delete(builder(resource).interactionModel(LDP.Container).container(root).build());

        assertThrows(StorageConflictException.class, () -> createResource(svc, child, LDP.RDFSource, resource),
                "Created a resource in a deleted container!");
        assertEquals(MISSING_RESOURCE, svc.get(child), "Check that nothing was stored");
        assertEquals(DELETED_RESOURCE, svc.get(resource), "Check that the container is still deleted");
    }

    @Test
    void testReplaceInDeletedContainer() {
        final TriplestoreResourceService svc = buildService(memRdfConnection);
        createResource(svc, resource, LDP.Container, root);
        createResource(svc, child, LDP.RDFSource, resource);
        final Metadata metadata = builder(svc.get(child)).build();
        svc.delete(metadata);
        svc.delete(builder(svc.get(resource)).build());

        final DatasetGraph dataset = DatasetGraphFactory.create();
        assertThrows(StorageConflictException.class, () -> svc.replace(metadata, dataset),
                "Replaced a resource in a deleted container!");
        assertEquals(DELETED_RESOURCE, svc.get(child), "Check that the resource is still deleted");
    }

    @Test
    void testDeleteContainerDuringCreation() throws Exception {
        final TriplestoreResourceService svc = buildService(memRdfConnection);
        try (final ExecutorService executor = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 50; i++) {
                final Node container = createURI(TRELLIS_DATA_PREFIX + "container" + i);
                final Node member = createURI(container.getURI() + "/member");
                createResource(svc, container, LDP.Container, root);

                final CyclicBarrier barrier = new CyclicBarrier(2);
                final Future<Boolean> deleted = executor.submit(() -> succeeds(barrier, () ->
                            svc.delete(builder(container).interactionModel(LDP.Container).container(root).build())));
                final Future<Boolean> created = executor.submit(() -> succeeds(barrier, () ->
                            createResource(svc, member, LDP.RDFSource, container)));

                assertNotEquals(deleted.get(), created.get(), "Check that exactly one of the requests succeeds");
                assertEquals(deleted.get(), DELETED_RESOURCE.equals(svc.get(container)), "Check the container");
                assertEquals(deleted.get(), MISSING_RESOURCE.equals(svc.get(member)), "Check the member");
            }
        }
    }

    @Test
    void testRemoteUpdates() {
        // A remote triplestore receives each request as text
        doAnswer(inv -> {
            memRdfConnection.update(UpdateFactory.create(inv.getArgument(0, UpdateRequest.class).toString()));
            return null;
        }).when(mockRdfConnection).update(any(UpdateRequest.class));
        doAnswer(inv -> memRdfConnection.queryAsk(QueryFactory.create(inv.getArgument(0, Query.class).toString())))
            .when(mockRdfConnection).queryAsk(any(Query.class));
        final TriplestoreResourceService local = buildService(memRdfConnection);
        final TriplestoreResourceService svc = buildService(mockRdfConnection);

        createResource(svc, resource, LDP.Container, root);
        createResource(svc, child, LDP.RDFSource, resource);
        final Metadata metadata = builder(resource).interactionModel(LDP.Container).container(root).build();
        assertThrows(StorageConflictException.class, () -> svc.delete(metadata), "Deleted a container with a member!");
        assertEquals(1L, local.get(child).stream(Trellis.PreferUserManaged).count(), "Check the description");

        svc.delete(builder(child).interactionModel(LDP.RDFSource).container(resource).build());
        svc.delete(metadata);
        assertThrows(StorageConflictException.class, () -> createResource(svc, child, LDP.RDFSource, resource),
                "Created a resource in a deleted container!");
        assertEquals(DELETED_RESOURCE, local.get(resource), "Check that the container was deleted");
    }

    private TriplestoreResourceService buildService(final RDFConnection connection) {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = connection;
        svc.idService = idService;
        svc.initialize();
        return svc;
    }

    private static void createResource(final TriplestoreResourceService svc, final Node identifier, final Node model,
            final Node container) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, identifier, DC.title, createLiteralString("title"));
        svc.create(builder(identifier).interactionModel(model).container(container).build(), dataset);
    }

    private static boolean succeeds(final CyclicBarrier barrier, final Runnable action) throws Exception {
        barrier.await();
        try {
            action.run();
            return true;
        } catch (final StorageConflictException ex) {
            return false;
        }
    }

    @Test
    void testPutLdpBc() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.idService = idService;
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("title"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.alternative, createLiteralString("alt title"));
        dataset.add(Trellis.PreferUserManaged, resource, RDFS.Nodes.label, createLiteralString("a label"));

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.BasicContainer).container(root).build(), dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.BasicContainer, 3L, 0L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add a child resource
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, DC.title, createLiteralString("title"));
        dataset.add(Trellis.PreferUserManaged, child, RDFS.Nodes.label, createLiteralString("label"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource)
                    .build(), dataset);
            svc.touch(resource);
        },
                "Unsuccessful create operation (basic containment)!");

        checkChild(later2, 2L, 1L).accept(svc.get(child));
        checkResource(later2, LDP.BasicContainer, 3L, 0L, 1L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(later2).accept(svc.get(root));

        // Now update the child resource
        dataset.clear();
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Update);
        dataset.add(Trellis.PreferUserManaged, child, RDFS.Nodes.seeAlso, createURI("http://www.example.com/"));
        dataset.add(Trellis.PreferUserManaged, child, RDFS.Nodes.label, createLiteralString("a label"));

        final Instant later3 = meanwhile();

        assertDoesNotThrow(() -> svc.replace(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset),
                "Unsuccessful create operation!");

        checkChild(later3, 2L, 2L).accept(svc.get(child));
        checkResource(later2, LDP.BasicContainer, 3L, 0L, 1L).accept(svc.get(resource));
        checkPredates(later3).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(later3).accept(svc.get(root));
    }

    @Test
    void testPutLdpDcSelf() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.idService = idService;
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.initialize();

        final Node container = createURI(resource.getURI() + "/");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("direct container"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.alternative, createLiteralString("alt title"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description,
                createLiteralString("LDP-DC pointing to self"));
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, container);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.hasMemberRelation, DC.relation);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.DirectContainer).membershipResource(container)
                    .memberRelation(DC.relation).container(root).build(), dataset);
            svc.touch(root);
        },
                                "Unsuccessful create operation!");

        checkResource(later, LDP.DirectContainer, 5L, 0L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add the child resources to the ldp-dc
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, DC.title, createLiteralString("ldp-dc (self) child resource"));

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(resource);
        }, "Unsuccessful create operation!");

        checkChild(evenLater, 1L, 0L).accept(svc.get(child));
        final var res = svc.get(resource);
        assertAll("Check resource", checkResource(res, resource, LDP.DirectContainer, evenLater));
        assertAll("Check resource stream", checkResourceStream(res, 5L, 0L, 0L, 1L, 1L));
        assertTrue(res.stream(LDP.PreferContainment).anyMatch(isEqual(Quad.create(LDP.PreferContainment,
                            container, LDP.contains, child))), "Missing contains triple!");
        assertTrue(res.stream(LDP.PreferMembership).anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                            container, DC.relation, child))), "Missing membership triple!");
        checkRoot(later, 1L).accept(svc.get(root));
        checkPredates(evenLater).accept(svc.get(root));
    }

    @Test
    void testPutLdpDc() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("direct container"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description, createLiteralString("LDP-DC test"));
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.hasMemberRelation, DC.relation);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.DirectContainer).container(root)
                    .memberRelation(DC.relation).membershipResource(members).build(), dataset);
            svc.touch(root);
        },
                            "Unsuccessful create operation!");

        checkResource(later, LDP.DirectContainer, 4L, 0L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add a membership resource
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, members, DC.title, createLiteralString("member resource"));

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(members).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkMember(evenLater, 1L, 0L, 0L).accept(svc.get(members));
        assertFalse(svc.get(members).getBinaryMetadata().isPresent(),
            "Unexpected binary metadata!");
        checkResource(later, LDP.DirectContainer, 4L, 0L, 0L).accept(svc.get(resource));
        checkPredates(evenLater).accept(svc.get(resource));
        checkRoot(evenLater, 2L).accept(svc.get(root));

        // Now add the child resources to the ldp-dc
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, DC.title, createLiteralString("ldp-dc child resource"));

        final Instant evenLater2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(members);
            svc.touch(resource);
        },
                "Unsuccessful create operation!");

        final Node container = createURI(resource.getURI() + "/");

        checkChild(evenLater2, 1L, 0L).accept(svc.get(child));
        checkResource(evenLater2, LDP.DirectContainer, 4L, 0L, 1L).accept(svc.get(resource));
        assertTrue(svc.get(resource).stream(LDP.PreferContainment)
            .anyMatch(isEqual(Quad.create(LDP.PreferContainment, container, LDP.contains, child))),
            "Missing contains triple!");
        checkMember(evenLater2, 1L, 0L, 1L).accept(svc.get(members));
        assertTrue(svc.get(members).stream(LDP.PreferMembership)
            .anyMatch(isEqual(Quad.create(LDP.PreferMembership, members, DC.relation, child))),
            "Missing membership triple!");
        checkRoot(evenLater, 2L).accept(svc.get(root));
        checkPredates(evenLater2).accept(svc.get(root));
    }

    @Test
    void testPutLdpDcMultiple() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("direct container"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description, createLiteralString("multiple LDP-DC test"));
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.hasMemberRelation, DC.relation);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.DirectContainer).container(root)
                    .membershipResource(members).memberRelation(DC.relation).build(), dataset);
            svc.touch(root);
        },
                            "Unsuccessful create operation!");

        checkResource(later, LDP.DirectContainer, 4L, 1L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        dataset.clear();
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);
        dataset.add(Trellis.PreferUserManaged, resource2, DC.title, createLiteralString("second LDP-DC"));
        dataset.add(Trellis.PreferUserManaged, resource2, DC.description, createLiteralString("another LDP-DC"));
        dataset.add(Trellis.PreferUserManaged, resource2, RDFS.Nodes.label,
                createLiteralString("test multple LDP-DCs"));
        dataset.add(Trellis.PreferUserManaged, resource2, SKOS.prefLabel.asNode(),
                createLiteralString("test multple LDP-DCs"));
        dataset.add(Trellis.PreferUserManaged, resource2, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource2, LDP.hasMemberRelation, DC.subject);

        final Instant later2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource2).interactionModel(LDP.DirectContainer).container(root)
                    .membershipResource(members).memberRelation(DC.subject).build(), dataset);
            svc.touch(root);
        },
                                "Unsuccessful create operation!");

        final var res = svc.get(resource2);
        assertAll("Check resource",
            () -> checkResource(res, resource2, LDP.DirectContainer, later2),
            () -> checkResourceStream(res, 6L, 0L, 1L, 0L, 0L));
        checkRoot(later2, 2L).accept(svc.get(root));

        // Now add a membership resource
        dataset.clear();
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);
        dataset.add(Trellis.PreferUserManaged, members, DC.title, createLiteralString("member resource"));
        dataset.add(Trellis.PreferUserManaged, members, DC.description, createLiteralString("LDP-RS membership test"));

        final Instant later3 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(members).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkMember(later3, 2L, 1L, 0L).accept(svc.get(members));
        final var res2 = svc.get(resource);
        assertAll("Check resource",
            () -> checkResource(later, LDP.DirectContainer, 4L, 1L, 0L).accept(res2),
            () -> checkPredates(later3).accept(res2));
        final var res3 = svc.get(resource2);
        assertAll("Check second resource",
            () -> checkPredates(later3).accept(res3),
            () -> checkResourceStream(res3, 6L, 0L, 1L, 0L, 0L));
        checkRoot(later3, 3L).accept(svc.get(root));

        // Now add the child resources to the ldp-dc
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, DC.title, createLiteralString("ldp-dc (1) child resource"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later4 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(resource);
            svc.touch(members);
        },
                "Unsuccessful create operation (multiple/primary direct containment)!");

        final Node container = createURI(resource.getURI() + "/");

        checkChild(later4, 1L, 1L).accept(svc.get(child));
        final var res4 = svc.get(resource);
        assertAll("Check resource",
            () -> checkResource(later2, LDP.DirectContainer, 4L, 1L, 1L).accept(res4),
            () -> assertTrue(res4.stream(LDP.PreferContainment)
                             .anyMatch(isEqual(Quad.create(LDP.PreferContainment,
                                         container, LDP.contains, child)))));
        final var res5 = svc.get(members);
        assertAll("Check member resource",
            () -> checkMember(later4, 2L, 1L, 1L).accept(res5),
            () -> assertTrue(res5.stream(LDP.PreferMembership)
                             .anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                                         members, DC.relation, child)))));
        final var res6 = svc.get(root);
        assertAll("Check root resource",
            () -> checkRoot(later3, 3L).accept(res6),
            () -> checkPredates(later4).accept(res6));

        // Now add a child resources to the other ldp-dc
        dataset.clear();
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);
        dataset.add(Trellis.PreferUserManaged, child2, DC.title, createLiteralString("ldp-dc (2) child resource"));

        final Instant later5 = meanwhile();
        final Node container2 = createURI(resource2.getURI() + "/");

        assertDoesNotThrow(() -> {
            svc.create(builder(child2).interactionModel(LDP.RDFSource).container(resource2)
                    .build(), dataset);
            svc.touch(members);
            svc.touch(resource2);
        },
                "Unsuccessful create operation (Multiple/secondary direct containment)!");

        final var res7 = svc.get(child2);
        assertAll("Check resource",
            () -> checkResource(res7, child2, LDP.RDFSource, later5),
            () -> checkResourceStream(res7, 1L, 0L, 1L, 0L, 0L));
        final var res8 = svc.get(resource2);
        assertAll("Check resource",
            () -> checkResource(res8, resource2, LDP.DirectContainer, later5),
            () -> checkResourceStream(res8, 6L, 0L, 1L, 0L, 1L),
            () -> assertTrue(res8.stream(LDP.PreferContainment)
                             .anyMatch(isEqual(Quad.create(LDP.PreferContainment,
                                         container2, LDP.contains, child2))), "Missing contains triple!"));
        final var res9 = svc.get(members);
        assertAll("Check member resource",
            () -> checkMember(later5, 2L, 1L, 2L).accept(res9),
            () -> assertTrue(res9.stream(LDP.PreferMembership)
                             .anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                                         members, DC.subject, child2)))));
        final var res10 = svc.get(root);
        assertAll("Check root resource",
            () -> checkRoot(later3, 3L).accept(res10),
            () -> checkPredates(later5).accept(res10));
    }

    @Test
    void testPutLdpDcMultipleInverse() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final Node container = createURI(resource.getURI() + "/");
        final Node container2 = createURI(resource2.getURI() + "/");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("direct container inverse"));
        dataset.add(Trellis.PreferUserManaged, resource, RDFS.Nodes.label, createLiteralString("LDP-DC test"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description, createLiteralString("LDP-DC inverse test"));
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.isMemberOfRelation, DC.relation);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.DirectContainer).container(root)
                    .membershipResource(members).memberOfRelation(DC.relation).build(),
                    dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.DirectContainer, 5L, 1L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, resource2, DC.title, createLiteralString("Second LDP-DC"));
        dataset.add(Trellis.PreferUserManaged, resource2, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource2, LDP.isMemberOfRelation, DC.subject);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource2).interactionModel(LDP.DirectContainer).container(root)
                    .membershipResource(members).memberOfRelation(DC.subject).build(), dataset);
            svc.touch(root);
        },
                                "Unsuccessful create operation!");

        final var res = svc.get(resource2);
        assertAll("Check resource",
            () -> checkResource(res, resource2, LDP.DirectContainer, evenLater),
            () -> checkResourceStream(res, 3L, 0L, 1L, 0L, 0L));
        checkRoot(evenLater, 2L).accept(svc.get(root));

        // Now add a membership resource
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, members, DC.title, createLiteralString("Membership resource"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(members).interactionModel(LDP.RDFSource).container(root).build(), dataset);
            svc.touch(root);
        }, "Unsuccessful membership resource create operation!");

        checkMember(evenLater2, 1L, 1L, 0L).accept(svc.get(members));
        final var res2 = svc.get(resource);
        assertAll("Check resource",
            () -> checkResource(later, LDP.DirectContainer, 5L, 1L, 0L).accept(res2),
            () -> checkPredates(evenLater2).accept(res2));
        final var res3 = svc.get(resource2);
        assertAll("Check second resource",
            () -> checkPredates(evenLater2).accept(res3),
            () -> checkResourceStream(res3, 3L, 0L, 1L, 0L, 0L));
        checkRoot(evenLater2, 3L).accept(svc.get(root));

        // Now add the child resources to the ldp-dc
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, DC.title, createLiteralString("Child resource"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater3 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(resource);
        }, "Unsuccessful create operation!");

        final var res4 = svc.get(child);
        assertAll("Check resource",
            () -> checkResource(res4, child, LDP.RDFSource, evenLater3),
            () -> checkResourceStream(res4, 1L, 0L, 1L, 1L, 0L));
        final var res5 = svc.get(resource);
        assertAll("Check resource",
            () -> checkResource(evenLater3, LDP.DirectContainer, 5L, 1L, 1L).accept(res5),
            () -> assertTrue(res5.stream(LDP.PreferContainment)
                             .anyMatch(isEqual(Quad.create(LDP.PreferContainment,
                                         container, LDP.contains, child))), "Missing contains triple!"));
        final var res6 = svc.get(members);
        assertAll("Check member resource",
            () -> checkMember(evenLater2, 1L, 1L, 0L).accept(res6),
            () -> checkPredates(evenLater3).accept(res6));
        final var res7 = svc.get(root);
        assertAll("Check root resource",
            () -> checkRoot(evenLater2, 3L).accept(res7),
            () -> checkPredates(evenLater3).accept(res7));

        // Now add a child resources to the other ldp-dc
        dataset.clear();
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);
        dataset.add(Trellis.PreferUserManaged, child2, DC.title, createLiteralString("Second child resource"));

        final Instant evenLater4 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child2).interactionModel(LDP.RDFSource).container(resource2).build(),
                    dataset);
            svc.touch(resource2);
        }, "Unsuccessful create operation!");

        final var res8 = svc.get(child2);
        assertAll("Check child resource",
            () -> checkResource(res8, child2, LDP.RDFSource, evenLater4),
            () -> checkResourceStream(res8, 1L, 0L, 1L, 1L, 0L));
        final var res9 = svc.get(resource2);
        assertAll("Check resource",
            () -> checkResource(res9, resource2, LDP.DirectContainer, evenLater4),
            () -> checkResourceStream(res9, 3L, 0L, 1L, 0L, 1L),
            () -> assertTrue(res9.stream(LDP.PreferContainment)
                             .anyMatch(isEqual(Quad.create(LDP.PreferContainment,
                                         container2, LDP.contains, child2))), "Missing contains triple!"));
        final var res10 = svc.get(members);
        assertAll("Check member resource",
            () -> checkMember(evenLater2, 1L, 1L, 0L).accept(res10),
            () -> checkPredates(evenLater4).accept(res10));
        final var res11 = svc.get(root);
        assertAll("Check root resource",
            () -> checkRoot(evenLater2, 3L).accept(res11),
            () -> checkPredates(evenLater4).accept(res11));
    }

    @Test
    void testPutLdpIc() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final DatasetGraph dataset = DatasetGraphFactory.create();
        final Node bnode0 = createBlankNode();
        final Node container = createURI(resource.getURI() + "/");
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("Indirect Container"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description, createLiteralString("Test LDP-IC"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.subject, createURI("http://example.com/subject"));
        dataset.add(Trellis.PreferUserManaged, resource, type, SKOS.Concept.asNode());
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.hasMemberRelation, RDFS.Nodes.label);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.insertedContentRelation, SKOS.prefLabel.asNode());
        dataset.add(Trellis.PreferAudit, resource, PROV.wasGeneratedBy, bnode0);
        dataset.add(Trellis.PreferAudit, bnode0, PROV.atTime,
                createLiteralDT(now().toString(), XSDDatatype.XSDdateTime));
        dataset.add(Trellis.PreferAudit, bnode0, type, PROV.Activity);
        dataset.add(Trellis.PreferAudit, bnode0, type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.IndirectContainer)
                    .container(root).memberRelation(RDFS.Nodes.label).membershipResource(members)
                    .insertedContentRelation(SKOS.prefLabel.asNode()).build(), dataset);
            svc.touch(root);
        },
                        "Unsuccessful create operation (indirect containment)!");

        checkResource(later, LDP.IndirectContainer, 7L, 4L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add a membership resource
        final Node bnode1 = createBlankNode();
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, members, DC.title, createLiteralString("Membership resource"));
        dataset.add(Trellis.PreferAudit, members, PROV.wasGeneratedBy, bnode1);
        dataset.add(Trellis.PreferAudit, bnode1, PROV.atTime,
                createLiteralDT(now().toString(), XSDDatatype.XSDdateTime));
        dataset.add(Trellis.PreferAudit, bnode1, type, PROV.Activity);
        dataset.add(Trellis.PreferAudit, bnode1, type, AS.Create);

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(members).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset);
            svc.touch(root);
        },
                "Unsuccessful create operation (indirect containment)!");

        checkMember(evenLater, 1L, 4L, 0L).accept(svc.get(members));
        final var res = svc.get(resource);
        assertAll("Check resource",
            () -> checkResource(later, LDP.IndirectContainer, 7L, 4L, 0L).accept(res),
            () -> checkPredates(evenLater).accept(res));
        checkRoot(evenLater, 2L).accept(svc.get(root));

        // Now add the child resources to the ldp-dc
        final Node bnode2 = createBlankNode();
        final Node label = createLiteralString("label-1");
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, SKOS.prefLabel.asNode(), label);
        dataset.add(Trellis.PreferAudit, child, PROV.wasGeneratedBy, bnode2);
        dataset.add(Trellis.PreferAudit, bnode2, type, AS.Create);
        dataset.add(Trellis.PreferAudit, bnode2, type, PROV.Activity);

        final Instant evenLater2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(members);
            svc.touch(resource);
        },
                "Unsuccessful create operation!");

        checkChild(evenLater2, 1L, 3L).accept(svc.get(child));
        final var res2 = svc.get(resource);
        assertAll("Check resource",
            () -> checkResource(evenLater2, LDP.IndirectContainer, 7L, 4L, 1L).accept(res2),
            () -> assertTrue(res2.stream(LDP.PreferContainment)
                             .anyMatch(isEqual(Quad.create(LDP.PreferContainment,
                                         container, LDP.contains, child))), "Missing contains triple!"));
        final var res3 = svc.get(members);
        assertAll("Check member resource",
            () -> checkMember(evenLater2, 1L, 4L, 1L).accept(res3),
            () -> assertTrue(res3.stream(LDP.PreferMembership)
                             .anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                                         members, RDFS.Nodes.label, label))), "Missing member triple!"));
        final var res4 = svc.get(root);
        assertAll("Check root resource",
            () -> checkRoot(evenLater, 2L).accept(res4),
            () -> checkPredates(evenLater2).accept(res4));
    }

    @Test
    void testPutLdpIcDefaultContent() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final Node container = createURI(resource.getURI() + "/");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("Indirect Container"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description,
                createLiteralString("LDP-IC with default content"));
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.hasMemberRelation, RDFS.Nodes.label);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.insertedContentRelation, LDP.MemberSubject);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.IndirectContainer).container(root)
                    .membershipResource(members).memberRelation(RDFS.Nodes.label)
                    .insertedContentRelation(LDP.MemberSubject).build(), dataset);
            svc.touch(root);
        },
                                "Unsuccessful create operation!");

        checkResource(later, LDP.IndirectContainer, 5L, 1L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add a membership resource
        final Node bnode = createBlankNode();
        dataset.clear();
        dataset.add(Trellis.PreferAudit, bnode, type, AS.Create);
        dataset.add(Trellis.PreferAudit, bnode, type, PROV.Activity);
        dataset.add(Trellis.PreferUserManaged, members, DC.title, createLiteralString("Member resource"));

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(members).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkResource(later, LDP.IndirectContainer, 5L, 1L, 0L).accept(svc.get(resource));
        checkPredates(evenLater).accept(svc.get(resource));
        checkMember(evenLater, 1L, 2L, 0L).accept(svc.get(members));
        checkRoot(evenLater, 2L).accept(svc.get(root));

        // Now add the child resources to the ldp-dc
        final Node label = createLiteralString("label1");
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, SKOS.prefLabel.asNode(), label);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(members);
            svc.touch(resource);
        },
                "Unsuccessful create operation!");

        checkChild(evenLater2, 1L, 1L).accept(svc.get(child));
        checkResource(evenLater2, LDP.IndirectContainer, 5L, 1L, 1L).accept(svc.get(resource));
        assertTrue(svc.get(resource).stream(LDP.PreferContainment)
            .anyMatch(isEqual(Quad.create(LDP.PreferContainment, container, LDP.contains, child))),
            "Missing contains triple!");
        checkMember(evenLater2, 1L, 2L, 1L).accept(svc.get(members));
        assertTrue(svc.get(members).stream(LDP.PreferMembership)
            .anyMatch(isEqual(Quad.create(LDP.PreferMembership, members, RDFS.Nodes.label, child))),
            "Missing membership triple!");
        checkRoot(evenLater, 2L).accept(svc.get(root));
        checkPredates(evenLater2).accept(svc.get(root));
    }

    @Test
    void testPutLdpIcMultipleStatements() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final Node container = createURI(resource.getURI() + "/");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        final Node bnode = createBlankNode();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("LDP-IC with multiple stmts"));
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.hasMemberRelation, RDFS.Nodes.label);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.insertedContentRelation, SKOS.prefLabel.asNode());
        dataset.add(Trellis.PreferAudit, resource, PROV.wasGeneratedBy, bnode);
        dataset.add(Trellis.PreferAudit, bnode, type, PROV.Activity);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.IndirectContainer).container(root)
                    .membershipResource(members).memberRelation(RDFS.Nodes.label)
                    .insertedContentRelation(SKOS.prefLabel.asNode()).build(), dataset);
            svc.touch(root);
        },
                "Unsuccessful create operation (multiple indirect containment)!");

        checkResource(later, LDP.IndirectContainer, 4L, 2L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        // Now add a membership resource
        dataset.clear();
        final Node bnode2 = createBlankNode();
        dataset.add(Trellis.PreferAudit, bnode2, type, AS.Create);
        dataset.add(Trellis.PreferAudit, bnode2, type, PROV.Activity);
        dataset.add(Trellis.PreferAudit, members, PROV.wasGeneratedBy, bnode2);
        dataset.add(Trellis.PreferUserManaged, members, DC.title, createLiteralString("Membership LDP-RS"));

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(members).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset);
            svc.touch(root);
        }, "Unsuccessful create operation!");

        checkMember(evenLater, 1L, 3L, 0L).accept(svc.get(members));
        checkResource(later, LDP.IndirectContainer, 4L, 2L, 0L).accept(svc.get(resource));
        checkPredates(evenLater).accept(svc.get(resource));
        checkRoot(evenLater, 2L).accept(svc.get(root));

        // Now add the child resources to the ldp-dc
        final Node label1 = createLiteralLang("Label", "en");
        final Node label2 = createLiteralLang("Zeichnung", "de");
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, SKOS.prefLabel.asNode(), label1);
        dataset.add(Trellis.PreferUserManaged, child, SKOS.prefLabel.asNode(), label2);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(members);
            svc.touch(resource);
        },
                "Unsuccessful create operation (indirect container child)!");

        checkChild(evenLater2, 2L, 1L).accept(svc.get(child));
        checkResource(evenLater2, LDP.IndirectContainer, 4L, 2L, 1L).accept(svc.get(resource));
        assertTrue(svc.get(resource).stream(LDP.PreferContainment)
            .anyMatch(isEqual(Quad.create(LDP.PreferContainment, container, LDP.contains, child))),
            "Missing contains triple!");
        checkMember(evenLater2, 1L, 3L, 2L).accept(svc.get(members));
        final var res = svc.get(members);
        assertTrue(res.stream(LDP.PreferMembership).anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                            members, RDFS.Nodes.label, label2))), "Missing member triple (1)!");
        assertTrue(res.stream(LDP.PreferMembership).anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                            members, RDFS.Nodes.label, label1))), "Missing member triple (2)!");
        checkRoot(evenLater, 2L).accept(svc.get(root));
        checkPredates(evenLater2).accept(svc.get(root));
    }

    @Test
    void testPutLdpIcMultipleResources() {
        final TriplestoreResourceService svc = new TriplestoreResourceService();
        svc.rdfConnection = RDFConnection.connect(wrap(DatasetGraphFactory.create()));
        svc.idService = idService;
        svc.initialize();

        final Node container = createURI(resource.getURI() + "/");
        final Node container2 = createURI(resource2.getURI() + "/");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        final Node bnode = createBlankNode();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString("First LDP-IC"));
        dataset.add(Trellis.PreferUserManaged, resource, DC.description, createLiteralString("Test multiple LDP-ICs"));
        dataset.add(Trellis.PreferUserManaged, resource, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.hasMemberRelation, RDFS.Nodes.label);
        dataset.add(Trellis.PreferUserManaged, resource, LDP.insertedContentRelation, SKOS.prefLabel.asNode());
        dataset.add(Trellis.PreferAudit, resource, PROV.wasGeneratedBy, bnode);
        dataset.add(Trellis.PreferAudit, bnode, type, PROV.Activity);
        dataset.add(Trellis.PreferAudit, bnode, type, AS.Create);

        final Instant later = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource).interactionModel(LDP.IndirectContainer)
                    .container(root).membershipResource(members).memberRelation(RDFS.Nodes.label)
                    .insertedContentRelation(SKOS.prefLabel.asNode()).build(), dataset);
            svc.touch(root);
        },
                "Unsuccessful create operation (multiple indirect containment 2)!");

        checkResource(later, LDP.IndirectContainer, 5L, 3L, 0L).accept(svc.get(resource));
        checkRoot(later, 1L).accept(svc.get(root));

        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, resource2, DC.title, createLiteralString("Second LDP-IC"));
        dataset.add(Trellis.PreferUserManaged, resource2, LDP.membershipResource, members);
        dataset.add(Trellis.PreferUserManaged, resource2, LDP.insertedContentRelation, SKOS.prefLabel.asNode());
        dataset.add(Trellis.PreferUserManaged, resource2, LDP.hasMemberRelation, RDFS.Nodes.label);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(resource2).interactionModel(LDP.IndirectContainer).container(root)
                    .membershipResource(members).memberRelation(RDFS.Nodes.label)
                    .insertedContentRelation(SKOS.prefLabel.asNode()).build(), dataset);
            svc.touch(root);
        },
                                "Unsuccessful create operation!");

        final var res = svc.get(resource2);
        assertAll("Check resource", checkResource(res, resource2, LDP.IndirectContainer, evenLater));
        assertAll("Check resource stream", checkResourceStream(res, 4L, 0L, 1L, 0L, 0L));
        checkRoot(evenLater, 2L).accept(svc.get(root));

        // Now add a membership resource
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, members, DC.title, createLiteralString("Shared member resource"));
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater2 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(members).interactionModel(LDP.RDFSource).container(root).build(),
                    dataset);
            svc.touch(root);
        }, "Unsuccessful member resource creation operation!");

        checkMember(evenLater2, 1L, 1L, 0L).accept(svc.get(members));
        checkResource(later, LDP.IndirectContainer, 5L, 3L, 0L).accept(svc.get(resource));
        checkPredates(evenLater2).accept(svc.get(resource));
        checkPredates(evenLater2).accept(svc.get(resource2));
        assertAll("Check resource stream", checkResourceStream(svc.get(resource2), 4L, 0L, 1L, 0L, 0L));
        checkRoot(evenLater, 3L).accept(svc.get(root));

        // Now add the child resources to the ldp-ic
        final Node label = createLiteralString("first label");
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child, SKOS.prefLabel.asNode(), label);
        dataset.add(Trellis.PreferAudit, createBlankNode(), type, AS.Create);

        final Instant evenLater3 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child).interactionModel(LDP.RDFSource).container(resource).build(),
                    dataset);
            svc.touch(members);
            svc.touch(resource);
        },
                "Unsuccessful child creation operation!");

        checkChild(evenLater3, 1L, 1L).accept(svc.get(child));
        checkResource(evenLater3, LDP.IndirectContainer, 5L, 3L, 1L).accept(svc.get(resource));
        assertTrue(svc.get(resource).stream(LDP.PreferContainment)
            .anyMatch(isEqual(Quad.create(LDP.PreferContainment, container, LDP.contains, child))),
            "Missing contains triple!");
        checkMember(evenLater3, 1L, 1L, 1L).accept(svc.get(members));
        assertTrue(svc.get(members).stream(LDP.PreferMembership)
            .anyMatch(isEqual(Quad.create(LDP.PreferMembership, members, RDFS.Nodes.label, label))),
            "Missing membership triple!");
        checkRoot(evenLater, 3L).accept(svc.get(root));
        checkPredates(evenLater3).accept(svc.get(root));

        // Now add the child resources to the ldp-ic
        final Node label2 = createLiteralString("second label");
        final Node bnode2 = createBlankNode();
        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, child2, SKOS.prefLabel.asNode(), label2);
        dataset.add(Trellis.PreferAudit, child2, PROV.wasGeneratedBy, bnode2);
        dataset.add(Trellis.PreferAudit, bnode2, type, AS.Create);
        dataset.add(Trellis.PreferAudit, bnode2, PROV.atTime,
                createLiteralDT(now().toString(), XSDDatatype.XSDdateTime));

        final Instant evenLater4 = meanwhile();

        assertDoesNotThrow(() -> {
            svc.create(builder(child2).interactionModel(LDP.RDFSource).container(resource2).build(),
                    dataset);
            svc.touch(members);
            svc.touch(resource2);
        },
                "Unsuccessful create operation!");

        final var res2 = svc.get(child2);
        assertAll("Check resource", checkResource(res2, child2, LDP.RDFSource, evenLater4));
        assertAll("Check resource stream", checkResourceStream(res2, 1L, 0L, 3L, 0L, 0L));
        checkResource(evenLater3, LDP.IndirectContainer, 5L, 3L, 1L).accept(svc.get(resource));
        checkPredates(evenLater4).accept(svc.get(resource));
        assertTrue(svc.get(resource).stream(LDP.PreferContainment)
            .anyMatch(isEqual(Quad.create(LDP.PreferContainment, container, LDP.contains, child))),
            "Missing containment triple!");
        final var res3 = svc.get(resource2);
        assertAll("Check resource", checkResource(res3, resource2, LDP.IndirectContainer, evenLater4));
        assertAll("Check resource stream", checkResourceStream(res3, 4L, 0L, 1L, 0L, 1L));
        assertTrue(res3.stream(LDP.PreferContainment).anyMatch(isEqual(Quad.create(LDP.PreferContainment,
                            container2, LDP.contains, child2))), "Missing containment triple!");
        checkMember(evenLater4, 1L, 1L, 2L).accept(svc.get(members));
        final var res4 = svc.get(members);
        assertTrue(res4.stream(LDP.PreferMembership).anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                            members, RDFS.Nodes.label, label))), "Missing member triple (1)!");
        assertTrue(res4.stream(LDP.PreferMembership).anyMatch(isEqual(Quad.create(LDP.PreferMembership,
                            members, RDFS.Nodes.label, label2))), "Missing member triple (2)!");
        checkRoot(evenLater, 3L).accept(svc.get(root));
        checkPredates(evenLater4).accept(svc.get(root));
    }

    @Test
    void testBuildRDFConnectionMemory() {

        final RDFConnection rdfConnection = TriplestoreResourceService.buildRDFConnection(null);
        assertNotNull(rdfConnection, "Missing RDFConnection, using in-memory dataset!");
        assertFalse(rdfConnection.isClosed(), "RDFConnection has been closed!");
        assertTrue(((RDFConnectionAdapter) rdfConnection).getLink() instanceof RDFLinkDataset, "Incorrect type");
    }

    @Test
    void testBuildRDFConnectionTDB() throws URISyntaxException {
        final File dir = new File(new File(getClass().getResource("/simplelogger.properties").toURI()).getParent(),
                "data");
        final RDFConnection rdfConnection = TriplestoreResourceService.buildRDFConnection(dir.getAbsolutePath());
        assertNotNull(rdfConnection, "Missing RDFConnection, using local file!");
        assertFalse(rdfConnection.isClosed(), "RDFConnection has been closed!");
        assertTrue(((RDFConnectionAdapter) rdfConnection).getLink() instanceof RDFLinkDataset, "Incorrect type");
    }

    @Test
    void testBuildRDFConnectionRemote() {
        final RDFConnection rdfConnection = TriplestoreResourceService.buildRDFConnection("http://localhost/sparql");
        assertNotNull(rdfConnection, "Missing RDFConnection, using local HTTP!");
        assertFalse(rdfConnection.isClosed(), "RDFConnection has been closed!");
        assertTrue(((RDFConnectionAdapter) rdfConnection).getLink() instanceof RDFLinkHTTP, "Incorrect type");
    }

    @Test
    void testBuildRDFConnectionRemoteHTTPS() {
        final RDFConnection rdfConnection = TriplestoreResourceService.buildRDFConnection("https://localhost/sparql");
        assertNotNull(rdfConnection, "Missing RDFConnection, using local HTTP!");
        assertFalse(rdfConnection.isClosed(), "RDFConnection has been closed!");
        assertTrue(((RDFConnectionAdapter) rdfConnection).getLink() instanceof RDFLinkHTTP, "Incorrect type");
    }

    @Test
    void testBuildExtensionMap() {
        final Map<String, Node> extensions = TriplestoreResourceService.buildExtensionMap(
                "foo=http://example.com/Foo,bar=http://example.com/Bar");
        assertEquals(2, extensions.size());
        assertEquals(createURI("http://example.com/Foo"), extensions.get("foo"));
        assertEquals(createURI("http://example.com/Bar"), extensions.get("bar"));
    }

    @Test
    void testBuildExtensionMapOddities() {
        final Map<String, Node> extensions = TriplestoreResourceService.buildExtensionMap(
                "foo, ,bar=http://example.com/Bar, baz = , = baz ");
        assertEquals(1, extensions.size());
        assertEquals(createURI("http://example.com/Bar"), extensions.get("bar"));
    }

    static Consumer<Resource> checkChild(final Instant time, final long properties, final long audit) {
        return res -> {
            assertAll("Check resource", checkResource(res, child, LDP.RDFSource, time));
            assertAll("Check resource stream", checkResourceStream(res, properties, 0L, audit, 0L, 0L));
        };
    }

    static Consumer<Resource> checkRoot(final Instant time, final long children) {
        return res -> {
            assertAll("Check resource", checkResource(res, root, LDP.BasicContainer, time));
            assertAll("Check resource stream", checkResourceStream(res, 0L, 5L, 0L, 0L, children));
        };
    }

    static Consumer<Resource> checkPredates(final Instant time) {
        return res -> assertTrue(res.getModified().isBefore(time), "Resource " + res.getIdentifier()
                + " has an unexpected lastModified date: " + res.getModified() + " !< " + time);
    }

    static Consumer<Resource> checkResource(final Instant time, final Node ldpType, final long properties,
            final long audit, final long children) {
        return res -> {
            assertAll("Check resource", checkResource(res, resource, ldpType, time));
            assertAll("Check resource stream", checkResourceStream(res, properties, 0L, audit, 0L, children));
        };
    }

    static Consumer<Resource> checkMember(final Instant time, final long properties, final long audit,
            final long membership) {
        return res -> {
            assertAll("Check resource", checkResource(res, members, LDP.RDFSource, time));
            assertAll("Check resource stream", checkResourceStream(res, properties, 0L, audit, membership, 0L));
        };
    }

    static Stream<Executable> checkResource(final Resource res, final Node identifier, final Node ldpType,
            final Instant time) {
        return Stream.of(
                () -> assertNotNull(res, "Missing resource!"),
                () -> assertEquals(identifier, res.getIdentifier(), "Incorrect identifier!"),
                () -> assertEquals(ldpType, res.getInteractionModel(), "Incorrect interaction model!"),
                () -> assertFalse(res.getModified().isBefore(time), "Non-sequential date!"),
                () -> assertFalse(res.getModified().isAfter(now().plusMillis(5L)), "modification date in the future!"));
    }

    static Stream<Executable> checkBinary(final Resource res, final Node identifier, final String mimeType) {
        return Stream.of(
                () -> assertNotNull(res, "Missing resource!"),
                () -> assertTrue(res.getBinaryMetadata().isPresent(), "missing binary metadata!"),
                () -> assertEquals(of(identifier), res.getBinaryMetadata().map(BinaryMetadata::getIdentifier),
                                   "Incorrect binary identifier!"),
                () -> assertEquals(mimeType, res.getBinaryMetadata().flatMap(BinaryMetadata::getMimeType).orElse(null),
                                   "Incorrect binary mimetype!"));
    }

    static Stream<Executable> checkResourceStream(final Resource res, final long userManaged,
            final long accessControl, final long audit, final long membership, final long containment) {
        final long serverManaged = 1; // LDP type triple
        final long total = userManaged + accessControl + audit + membership + containment + serverManaged;
        return Stream.of(
                () -> assertEquals(serverManaged, res.stream(Trellis.PreferServerManaged).count(),
                                   "Incorrect server triple count!"),
                () -> assertEquals(userManaged, res.stream(Trellis.PreferUserManaged).count(),
                                   "Incorrect user triple count!"),
                () -> assertEquals(accessControl, res.stream(Trellis.PreferAccessControl).count(),
                                   "Incorrect ACL triple count!"),
                () -> assertEquals(audit, res.stream(Trellis.PreferAudit).count(), "Incorrect audit triple count!"),
                () -> assertEquals(membership, res.stream(LDP.PreferMembership).count(),
                                   "Incorrect member triple count!"),
                () -> assertEquals(containment, res.stream(LDP.PreferContainment).count(),
                                   "Incorrect containment triple count!"),
                () -> assertEquals(total, res.stream().count(), "Incorrect total triple count!"));
    }

    static Instant meanwhile() {
        final Instant t1 = now();
        await().until(() -> isReallyLaterThan(t1));
        final Instant t2 = now();
        await().until(() -> isReallyLaterThan(t2));
        return t2;
    }

    static boolean isReallyLaterThan(final Instant time) {
        final Instant t = now();
        return t.isAfter(time) && (t.toEpochMilli() > time.toEpochMilli() || t.getNano() > time.getNano());
    }
}

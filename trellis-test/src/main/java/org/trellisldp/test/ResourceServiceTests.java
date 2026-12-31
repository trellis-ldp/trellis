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
package org.trellisldp.test;

import static java.time.Instant.now;
import static java.time.temporal.ChronoUnit.MILLIS;
import static java.util.Arrays.asList;
import static java.util.Optional.of;
import static java.util.function.Predicate.isEqual;
import static java.util.stream.Collectors.toSet;
import static java.util.stream.Stream.generate;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralLang;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.junit.jupiter.api.Assertions.*;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_BNODE_PREFIX;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.normalizeIdentifier;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.atlas.json.JSON;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.apache.jena.vocabulary.SKOS;
import org.junit.jupiter.api.function.Executable;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.PROV;
import org.trellisldp.vocabulary.Trellis;

/**
 * Resource Service tests.
 */
public interface ResourceServiceTests {

    String SUBJECT0 = "http://example.com/subject/0";

    String SUBJECT1 = "http://example.com/subject/1";

    String SUBJECT2 = "http://example.com/subject/2";

    String SLASH = "/";

    long LARGE_SIZE = 5_000_000_000L;

    /**
     * Get the resource service implementation.
     * @return the resource service implementation
     */
    ResourceService getResourceService();

    /**
     * Run the tests.
     * @return the tests
     */
    default Stream<Executable> runTests() {
        return Stream.of(this::testCreateResource,
                this::testReplaceResource,
                this::testDeleteResource,
                this::testAddImmutableData,
                this::testLdpRs,
                this::testLdpNr,
                this::testLdpC,
                this::testLdpBC,
                this::testLdpDC,
                this::testLdpIC,
                this::testMembers,
                this::testMembersEmpty,
                this::testMemberCount,
                this::testProperties,
                this::testLinkset,
                this::testIdentifierGeneration);
    }

    /**
     * Get the resource identifier prefix.
     * @return the IRI prefix
     */
    default String getIdentifierPrefix() {
        return TRELLIS_DATA_PREFIX;
    }

    /**
     * Get the binary identifier.
     * @param identifier the resource identifier
     * @return the binary identifier
     */
    default String getBinaryIdentifier(final Node identifier) {
        return "binary:location/" + getResourceService().generateIdentifier();
    }

    /**
     * Test creating a resource.
     */
    default void testCreateResource() {
        final Node identifier = createURI(getIdentifierPrefix() + getResourceService().generateIdentifier());
        final DatasetGraph dataset = buildDataset(identifier, "Creation Test", SUBJECT1);
        assertEquals(MISSING_RESOURCE, getResourceService().get(identifier),
                "Check for no pre-existing LDP-RS");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(identifier)
                    .interactionModel(LDP.RDFSource)
                    .container(createURI(getIdentifierPrefix())).build(), dataset),
                            "Check that the resource was successfully created");
        final Resource res = getResourceService().get(identifier);
        assertAll("Check resource stream", res.stream(Trellis.PreferUserManaged)
                .filter(quad -> !quad.getPredicate().equals(type))
                .map(q -> () -> assertTrue(dataset.contains(q), "Verify that the quad is from the dataset: " + q)));
    }

    /**
     * Test replacing a resource.
     */
    default void testReplaceResource() {
        final Node identifier = createURI(getIdentifierPrefix() + getResourceService().generateIdentifier());
        final DatasetGraph dataset = buildDataset(identifier, "Replacement Test", SUBJECT2);
        assertEquals(MISSING_RESOURCE, getResourceService().get(identifier),
                "Check for no pre-existing LDP-RS");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(identifier)
                    .interactionModel(LDP.RDFSource)
                    .container(createURI(getIdentifierPrefix())).build(), dataset),
                            "Check that the LDP-RS was successfully created");

        dataset.clear();
        dataset.add(Trellis.PreferUserManaged, identifier, SKOS.prefLabel.asNode(),
                createLiteralString("preferred label"));
        dataset.add(Trellis.PreferUserManaged, identifier, SKOS.altLabel.asNode(),
                createLiteralString("alternate label"));
        dataset.add(Trellis.PreferUserManaged, identifier, DC.type, SKOS.Concept.asNode());

        assertDoesNotThrow(() -> getResourceService().replace(Metadata.builder(identifier)
                    .interactionModel(LDP.RDFSource)
                    .container(createURI(getIdentifierPrefix())).build(), dataset),
                            "Check that the LDP-RS was successfully replaced");
        final Resource res = getResourceService().get(identifier);
        assertAll("Check the replaced LDP-RS stream", res.stream(Trellis.PreferUserManaged)
            .filter(q -> !q.getPredicate().equals(type))
            .map(q -> () -> assertTrue(dataset.contains(q), "Check that the quad comes from the dataset: " + q)));
        assertEquals(3L, res.stream(Trellis.PreferUserManaged).filter(q -> !q.getPredicate().equals(type)).count(),
                "Check the total user-managed triple count");
    }

    /**
     * Test deleting a resource.
     */
    default void testDeleteResource() {
        final Node identifier = createURI(getIdentifierPrefix() + getResourceService().generateIdentifier());
        final DatasetGraph dataset = buildDataset(identifier, "Deletion Test", SUBJECT1);
        assertEquals(MISSING_RESOURCE, getResourceService().get(identifier),
                "Check that the resource doesn't exist");

        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(identifier)
                            .interactionModel(LDP.RDFSource)
                            .container(createURI(getIdentifierPrefix())).build(), dataset),
                                    "Check that the resource was successfully created");
        assertNotEquals(DELETED_RESOURCE, getResourceService().get(identifier),
                "Check that the resource isn't currently 'deleted'");

        assertDoesNotThrow(() -> getResourceService().delete(Metadata.builder(identifier)
                .interactionModel(LDP.RDFSource)
                .container(createURI(getIdentifierPrefix())).build()),
                "Check that the delete operation succeeded");
        final Resource resource = getResourceService().get(identifier);
        assertTrue(DELETED_RESOURCE.equals(resource) || MISSING_RESOURCE.equals(resource),
                        "Verify that the resource is marked as deleted or missing");
    }

    /**
     * Test adding immutable data.
     */
    default void testAddImmutableData() {
        final Node identifier = createURI(getIdentifierPrefix() + getResourceService().generateIdentifier());
        final DatasetGraph dataset0 = buildDataset(identifier, "Immutable Resource Test", SUBJECT2);
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(identifier)
                    .interactionModel(LDP.RDFSource)
                    .container(createURI(getIdentifierPrefix())).build(), dataset0),
                            "Check the successful creation of an LDP-RS");

        final DatasetGraph dataset1 = buildAuditDataset(identifier, AS.Create);

        assertDoesNotThrow(() -> getResourceService().add(identifier, dataset1),
                "Check the successful addition of audit quads");

        final Resource res = getResourceService().get(identifier);
        assertAll("Check the audit stream", res.stream(Trellis.PreferAudit)
                .map(q -> () -> assertTrue(dataset1.contains(q), "Check that the audit stream includes: " + q)));
        assertEquals(4L, res.stream(Trellis.PreferAudit).count(), "Check the audit triple count");

        final DatasetGraph dataset2 = buildAuditDataset(identifier, AS.Update);

        assertDoesNotThrow(() -> getResourceService().add(identifier, dataset2),
                "Check that audit triples are added successfully");

        final Resource res2 = getResourceService().get(identifier);

        assertAll("Check the audit stream", res2.stream(Trellis.PreferAudit)
                .map(q -> () -> assertTrue(dataset1.contains(q) || dataset2.contains(q),
                        "Check that the audit stream includes: " + q)));
        assertEquals(8L, res2.stream(Trellis.PreferAudit).count(), "Check the audit triple count");
    }

    /**
     * Test an LDP:RDFSource.
     */
    default void testLdpRs() {
        final Instant time = now();
        final Node identifier = createURI(getIdentifierPrefix() + getResourceService().generateIdentifier());
        final DatasetGraph dataset = buildDataset(identifier, "Create LDP-RS Test", SUBJECT1);
        assertEquals(MISSING_RESOURCE, getResourceService().get(identifier),
                "Check for no pre-existing LDP-RS");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(identifier)
                    .interactionModel(LDP.RDFSource)
                    .container(createURI(getIdentifierPrefix())).build(), dataset),
                            "Check the creation of an LDP-RS");
        final Resource res = getResourceService().get(identifier);
        assertAll("Check the LDP-RS resource", checkResource(res, identifier, LDP.RDFSource, time, dataset));
        assertEquals(3L, res.stream(Trellis.PreferUserManaged).filter(q -> !q.getPredicate().equals(type)).count(),
                "Check the user triple count");
    }

    /**
     * Test an LDP:NonRDFSource.
     */
    default void testLdpNr() {
        final Instant time = now();
        final Node identifier = createURI(getIdentifierPrefix() + getResourceService().generateIdentifier());
        final DatasetGraph dataset = buildDataset(identifier, "Create LDP-NR Test", SUBJECT2);
        final Node binaryLocation = createURI(getBinaryIdentifier(identifier));
        final BinaryMetadata binary = BinaryMetadata.builder(binaryLocation).mimeType("text/plain")
            .size(LARGE_SIZE).build();

        assertEquals(MISSING_RESOURCE, getResourceService().get(identifier),
                "Check for no pre-existing LDP-NR");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(identifier)
                    .interactionModel(LDP.NonRDFSource)
                    .container(createURI(getIdentifierPrefix())).binary(binary).build(), dataset),
                            "Check the creation of an LDP-NR");
        final Resource res = getResourceService().get(identifier);
        assertAll("Check the LDP-NR resource", checkResource(res, identifier, LDP.NonRDFSource, time, dataset));
        assertEquals(3L, res.stream(Trellis.PreferUserManaged).filter(q -> !q.getPredicate().equals(type)).count(),
                "Check the user-managed count of the LDP-NR");
        res.getBinaryMetadata().ifPresent(b -> {
            assertEquals(binaryLocation, b.getIdentifier(), "Check the binary identifier");
            assertEquals(of("text/plain"), b.getMimeType(), "Check the binary mimeType");
            assertEquals(of(LARGE_SIZE), b.getSize(), "Check the binary size");
        });
    }

    /**
     * Test an LDP:Container.
     */
    default void testLdpC() {
        final Instant time = now();
        final String base = getIdentifierPrefix() + getResourceService().generateIdentifier() + SLASH;
        final Node identifier = createURI(base);
        final Node child1 = createURI(base + "child01");
        final Node child2 = createURI(base + "child02");
        final Node normalized = normalizeIdentifier(identifier);

        final DatasetGraph dataset0 = buildDataset(identifier, "Container Test", SUBJECT0);
        final DatasetGraph dataset1 = buildDataset(child1, "Contained Child 1", SUBJECT1);
        final DatasetGraph dataset2 = buildDataset(child2, "Contained Child2", SUBJECT2);
        assertEquals(MISSING_RESOURCE, getResourceService().get(normalized),
                "Check for no pre-existing LDP-C");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(normalized)
                    .interactionModel(LDP.Container)
                    .container(createURI(getIdentifierPrefix())).build(), dataset0),
                            "Check that the LDP-C is created successfully");


        assertEquals(MISSING_RESOURCE, getResourceService().get(child1),
                "Check for no child1 resource");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child1)
                    .interactionModel(LDP.RDFSource)
                    .container(normalized).build(), dataset1),
                "Check that the first child was successfully created in the LDP-C");


        assertEquals(MISSING_RESOURCE, getResourceService().get(child2),
                "Check for no child2 resource");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child2)
                    .interactionModel(LDP.RDFSource)
                    .container(normalized).build(), dataset2),
                "Check that the second child was successfully created in the LDP-C");

        final Resource res = getResourceService().get(normalized);
        assertAll("Check the LDP-C resource", checkResource(res, normalized, LDP.Container, time, dataset0));
        assertEquals(2L, res.stream(LDP.PreferContainment).count(), "Check the containment triple count");
        final Set<Triple> graph = res.stream(LDP.PreferContainment).map(Quad::asTriple).collect(toSet());
        assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child1)),
                "Check that child1 is contained in the LDP-C");
        assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child2)),
                "Check that child2 is contained in the LDP-C");
        assertEquals(3L, res.stream(Trellis.PreferUserManaged).filter(q -> !q.getPredicate().equals(type)).count(),
                "Check the user-managed triple count");
    }

    /**
     * Test an LDP:BasicContainer.
     */
    default void testLdpBC() {
        final Instant time = now();
        final String base = getIdentifierPrefix() + getResourceService().generateIdentifier() + SLASH;
        final Node identifier = createURI(base);
        final Node child1 = createURI(base + "child11");
        final Node child2 = createURI(base + "child12");
        final Node normalized = normalizeIdentifier(identifier);

        final DatasetGraph dataset0 = buildDataset(identifier, "Basic Container Test", SUBJECT0);
        final DatasetGraph dataset1 = buildDataset(child1, "Contained Child 1", SUBJECT1);
        final DatasetGraph dataset2 = buildDataset(child2, "Contained Child2", SUBJECT2);
        assertEquals(MISSING_RESOURCE, getResourceService().get(normalized),
                "Check for a pre-existing LDP-BC");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(normalized)
                    .interactionModel(LDP.BasicContainer)
                    .container(createURI(getIdentifierPrefix())).build(), dataset0),
                            "Check that creating an LDP-BC succeeds");


        assertEquals(MISSING_RESOURCE, getResourceService().get(child1),
                "Check for no child1 resource");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child1)
                    .interactionModel(LDP.RDFSource).container(normalized).build(), dataset1),
                            "Check that child1 is created");


        assertEquals(MISSING_RESOURCE, getResourceService().get(child2),
                "Check for no child2 resource");
        assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child2)
                    .interactionModel(LDP.RDFSource).container(normalized).build(), dataset2),
                            "Check that child2 is created");

        final Resource res = getResourceService().get(normalized);
        assertAll("Check the LDP-BC resource", checkResource(res, normalized, LDP.BasicContainer, time, dataset0));
        assertEquals(2L, res.stream(LDP.PreferContainment).count(), "Check the containment triple count");

        final Set<Triple> graph = res.stream(LDP.PreferContainment).map(Quad::asTriple).collect(toSet());
        assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child1)),
                "Check that child1 is contained in the LDP-BC");
        assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child2)),
                "Check that child2 is contained in the LDP-BC");
        assertEquals(3L, res.stream(Trellis.PreferUserManaged).filter(q -> !q.getPredicate().equals(type)).count(),
                "Check the user-managed triple count");
        assertEquals(0L, res.stream(LDP.PreferMembership).count(), "Check for an absence of membership triples");
    }

    /**
     * Test an LDP:DirectContainer.
     */
    default void testLdpDC() {
        // Only test DC if the backend supports it
        if (getResourceService().supportedInteractionModels().contains(LDP.DirectContainer)) {
            final Instant time = now();
            final String base = getIdentifierPrefix() + getResourceService().generateIdentifier() + SLASH;
            final Node identifier = createURI(base);
            final Node member = createURI(base + "member");
            final Node child1 = createURI(base + "child1");
            final Node child2 = createURI(base + "child2");
            final Node normalized = normalizeIdentifier(identifier);

            final DatasetGraph dataset0 = buildDataset(identifier, "Direct Container Test", SUBJECT0);
            final DatasetGraph dataset1 = buildDataset(child1, "Child 1", SUBJECT1);
            final DatasetGraph dataset2 = buildDataset(child2, "Child 2", SUBJECT2);
            dataset0.add(Trellis.PreferUserManaged, identifier, LDP.membershipResource, member);
            dataset0.add(Trellis.PreferUserManaged, identifier, LDP.isMemberOfRelation, DC.isPartOf);

            assertEquals(MISSING_RESOURCE, getResourceService().get(normalized),
                    "Check that the DC doesn't exist");
            assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(normalized)
                        .membershipResource(member).memberOfRelation(DC.isPartOf)
                        .interactionModel(LDP.DirectContainer)
                        .container(createURI(getIdentifierPrefix())).build(), dataset0),
                                "Check that creating the LDP-DC succeeds");


            assertEquals(MISSING_RESOURCE, getResourceService().get(child1),
                    "Check that no child resource exists");
            assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child1)
                        .interactionModel(LDP.RDFSource).container(normalized).build(), dataset1),
                                "Check that the child resource is successfully created");


            assertEquals(MISSING_RESOURCE, getResourceService().get(child2),
                    "Check that no child2 resource exists");
            assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child2)
                        .interactionModel(LDP.RDFSource).container(normalized).build(), dataset2),
                                "Check that the child2 resource is successfully created");

            final Resource res = getResourceService().get(normalized);
            assertAll("Check the resource", checkResource(res, normalized, LDP.DirectContainer, time, dataset0));
            assertEquals(of(member), res.getMembershipResource(), "Check for ldp:membershipResource");
            assertEquals(of(DC.isPartOf), res.getMemberOfRelation(), "Check for ldp:isMemberOfRelation");
            assertFalse(res.getMemberRelation().isPresent(), "Check for no ldp:hasMemberRelation");
            assertFalse(res.getInsertedContentRelation().filter(isEqual(LDP.MemberSubject).negate()).isPresent(),
                    "Check for no ldp:InsertedContentRelation, excepting ldp:MemberSubject");
            assertEquals(2L, res.stream(LDP.PreferContainment).count(), "Check the containment count");

            final Set<Triple> graph = res.stream(LDP.PreferContainment).map(Quad::asTriple).collect(toSet());
            assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child1)),
                    "Check that child1 is contained in the LDP-DC");
            assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child2)),
                    "Check that child2 is contained in the LDP-DC");
            assertEquals(5L, res.stream(Trellis.PreferUserManaged).filter(q ->
                        !q.getPredicate().equals(type)).count(), "Check the user-managed triple count");
        }
    }

    /**
     * Test an LDP:IndirectContainer.
     */
    default void testLdpIC() {
        // Only execute this test if the backend supports it
        if (getResourceService().supportedInteractionModels().contains(LDP.IndirectContainer)) {
            final Instant time = now();
            final String base = getIdentifierPrefix() + getResourceService().generateIdentifier() + SLASH;
            final Node identifier = createURI(base);
            final Node normalized = normalizeIdentifier(identifier);
            final Node member = createURI(base + "member");
            final Node child1 = createURI(base + "child1");
            final Node child2 = createURI(base + "child2");

            final DatasetGraph dataset0 = buildDataset(identifier, "Indirect Container Test", SUBJECT0);
            final DatasetGraph dataset1 = buildDataset(child1, "Indirect Container Child 1", SUBJECT1);
            final DatasetGraph dataset2 = buildDataset(child2, "Indirect Container Child 2", SUBJECT2);
            dataset0.add(Trellis.PreferUserManaged, identifier, LDP.membershipResource, member);
            dataset0.add(Trellis.PreferUserManaged, identifier, LDP.hasMemberRelation, DC.relation);
            dataset0.add(Trellis.PreferUserManaged, identifier, LDP.insertedContentRelation,
                    FOAF.primaryTopic.asNode());

            assertEquals(MISSING_RESOURCE, getResourceService().get(normalized),
                    "Check for a missing resource");
            assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(normalized)
                        .membershipResource(member).memberRelation(DC.relation)
                        .insertedContentRelation(FOAF.primaryTopic.asNode())
                        .interactionModel(LDP.IndirectContainer)
                        .container(createURI(getIdentifierPrefix())).build(), dataset0),
                                "Check that creating a resource succeeds");

            assertEquals(MISSING_RESOURCE, getResourceService().get(child1),
                    "Check that the child resource doesn't exist");
            assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child1)
                        .interactionModel(LDP.RDFSource).container(normalized).build(), dataset1),
                                "Check that creating a child resource succeeds");

            assertEquals(MISSING_RESOURCE, getResourceService().get(child2),
                    "Check that the child resource doesn't exist");
            assertDoesNotThrow(() -> getResourceService().create(Metadata.builder(child2)
                        .interactionModel(LDP.RDFSource).container(normalized).build(), dataset2),
                                "Check that creating the child resource succeeds");

            final Resource res = getResourceService().get(normalized);
            assertAll("Check the resource", checkResource(res, normalized, LDP.IndirectContainer, time, dataset0));
            assertEquals(of(member), res.getMembershipResource(), "Check for ldp:membershipResource");
            assertEquals(of(DC.relation), res.getMemberRelation(), "Check for ldp:hasMemberRelation");
            assertEquals(of(FOAF.primaryTopic.asNode()), res.getInsertedContentRelation(),
                    "Check for ldp:insertedContentRelation");
            assertFalse(res.getMemberOfRelation().isPresent(), "Check for no ldp:isMemberOfRelation");
            assertEquals(2L, res.stream(LDP.PreferContainment).count(), "Check the containment triple count");

            final Set<Triple> graph = res.stream(LDP.PreferContainment).map(Quad::asTriple).collect(toSet());
            assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child1)),
                    "Check that child1 is contained in the LDP-IC");
            assertTrue(graph.contains(Triple.create(identifier, LDP.contains, child2)),
                    "Check that child2 is contained in the LDP-IC");
            assertEquals(6L, res.stream(Trellis.PreferUserManaged).filter(q ->
                        !q.getPredicate().equals(type)).count(), "Check the total triple count");
        }
    }

    /**
     * Test reading the members of a container in pages.
     */
    default void testMembers() {
        final ResourceService svc = getResourceService();
        final Instant time = now().truncatedTo(MILLIS);
        final Node container = createURI(getIdentifierPrefix() + svc.generateIdentifier());
        final String base = container.getURI() + SLASH;
        createMember(container, createURI(getIdentifierPrefix()), LDP.BasicContainer, null);

        // Sorted by code point, which differs from the order of most languages
        final Node upper = createURI(base + "B");
        final Node lower = createURI(base + "a");
        final Node dash = createURI(base + "b-2");
        final Node digit = createURI(base + "b1");
        final BinaryMetadata text = BinaryMetadata.builder(createURI(getBinaryIdentifier(digit)))
            .mimeType("image/png").size(0L).build();
        final BinaryMetadata unknown = BinaryMetadata.builder(createURI(getBinaryIdentifier(lower))).build();
        createMember(digit, container, LDP.NonRDFSource, text);
        createMember(lower, container, LDP.NonRDFSource, unknown);
        createMember(dash, container, LDP.BasicContainer, null);
        createMember(upper, container, LDP.RDFSource, null);
        // This is a member of another container
        createMember(createURI(dash.getURI() + "/child"), dash, LDP.RDFSource, null);

        final List<ContainerMember> members = svc.getMembers(container, null, 10);
        assertEquals(List.of(upper, lower, dash, digit), members.stream().map(ContainerMember::identifier).toList(),
                "Check the order of the members");
        assertEquals(List.of(LDP.RDFSource, LDP.NonRDFSource, LDP.BasicContainer, LDP.NonRDFSource),
                members.stream().map(ContainerMember::interactionModel).toList(), "Check the types");
        members.forEach(member -> {
            assertFalse(member.modified().isBefore(time), "Check the modification time (1)");
            assertFalse(member.modified().isAfter(now()), "Check the modification time (2)");
            assertEquals(svc.get(member.identifier()).getModified(), member.modified(),
                    "Check that the modification time is the one of the resource");
        });
        assertEquals(List.of(false, true, false, true), members.stream().map(m -> m.binary().isPresent()).toList(),
                "Check which members have a binary");
        assertEquals(of(unknown.getIdentifier()), members.get(1).binary().map(BinaryMetadata::getIdentifier),
                "Check the location of the binary without a media type");
        assertEquals(of(text.getIdentifier()), members.get(3).binary().map(BinaryMetadata::getIdentifier),
                "Check the location of the binary with a media type");
        assertFalse(members.get(1).binary().flatMap(BinaryMetadata::getMimeType).isPresent(),
                "Check for no media type");
        assertEquals(text.getMimeType(), members.get(3).binary().flatMap(BinaryMetadata::getMimeType),
                "Check the media type");
        assertFalse(members.get(1).binary().flatMap(BinaryMetadata::getSize).isPresent(), "Check for no size");
        assertEquals(of(0L), members.get(3).binary().flatMap(BinaryMetadata::getSize), "Check the size");
        assertFalse(svc.get(lower).getBinaryMetadata().flatMap(BinaryMetadata::getSize).isPresent(),
                "Check for no size in the resource");
        assertEquals(4L, svc.countMembers(container), "Check the number of members");
        assertEquals(4L, svc.countMembers(createURI(base)), "Check that a trailing slash makes no difference");
        assertEquals(members.size(), svc.getMembers(createURI(base), null, 10).size(),
                "Check that a trailing slash makes no difference");

        assertEquals(List.of(upper, lower), getMemberIdentifiers(container, null, 2), "Check the first page");
        assertEquals(List.of(dash, digit), getMemberIdentifiers(container, lower, 2), "Check the second page");
        assertEquals(List.of(), getMemberIdentifiers(container, digit, 2), "Check the page after the last member");

        svc.delete(Metadata.builder(lower).interactionModel(LDP.NonRDFSource).container(container).build());
        assertEquals(List.of(dash, digit), getMemberIdentifiers(container, lower, 2),
                "Check the page after a deleted member");
        assertEquals(List.of(upper, dash, digit), getMemberIdentifiers(container, null, 10),
                "Check that a deleted resource is not a member");
        assertEquals(3L, svc.countMembers(container), "Check the number of members after a deletion");
    }

    /**
     * Test reading the members of resources that have none.
     */
    default void testMembersEmpty() {
        final Node container = createURI(getIdentifierPrefix() + getResourceService().generateIdentifier());
        final Node resource = createURI(container.getURI() + "/child");
        assertEquals(List.of(), getMemberIdentifiers(container, null, 10), "Check a missing resource");
        assertEquals(0L, getResourceService().countMembers(container), "Check the count of a missing resource");

        createMember(container, createURI(getIdentifierPrefix()), LDP.BasicContainer, null);
        assertEquals(List.of(), getMemberIdentifiers(container, null, 10), "Check an empty container");
        assertEquals(0L, getResourceService().countMembers(container), "Check the count of an empty container");

        createMember(resource, container, LDP.RDFSource, null);
        assertEquals(List.of(), getMemberIdentifiers(resource, null, 10), "Check a resource that is not a container");
        assertEquals(0L, getResourceService().countMembers(resource),
                "Check the count of a resource that is not a container");
    }

    /**
     * Test that the number of members follows each kind of change.
     */
    default void testMemberCount() {
        final ResourceService svc = getResourceService();
        final Node root = createURI(getIdentifierPrefix());
        final Node container = createURI(getIdentifierPrefix() + svc.generateIdentifier());
        final Node first = createURI(container.getURI() + "/first");
        final Node second = createURI(container.getURI() + "/second");

        // A resource can be created before its container
        createMember(first, container, LDP.RDFSource, null);
        createMember(container, root, LDP.BasicContainer, null);
        assertEquals(1L, svc.countMembers(container), "Check the count with a member older than the container");
        createMember(second, container, LDP.RDFSource, null);
        assertEquals(2L, svc.countMembers(container), "Check the count after adding a member");

        final long siblings = svc.countMembers(root);
        svc.replace(Metadata.builder(second).interactionModel(LDP.RDFSource).container(container).build(),
                buildDataset(second, "Replaced Member", SUBJECT2));
        svc.replace(Metadata.builder(container).interactionModel(LDP.BasicContainer).container(root).build(),
                buildDataset(container, "Replaced Container", SUBJECT2));
        svc.touch(container);
        assertEquals(2L, svc.countMembers(container), "Check that replacing resources does not change the count");
        assertEquals(siblings, svc.countMembers(root), "Check that the count of the parent does not change");

        final Metadata deleted = Metadata.builder(second).interactionModel(LDP.RDFSource).container(container).build();
        svc.delete(deleted);
        assertEquals(1L, svc.countMembers(container), "Check the count after a deletion");
        svc.delete(deleted);
        assertEquals(1L, svc.countMembers(container), "Check that a second deletion does not change the count");
        createMember(second, container, LDP.RDFSource, null);
        assertEquals(2L, svc.countMembers(container), "Check the count after creating a deleted member again");
        assertEquals(getMemberIdentifiers(container, null, 10).size(), svc.countMembers(container),
                "Check that the count matches the members");
    }

    /**
     * Test reading some of the properties of several resources.
     */
    default void testProperties() {
        final ResourceService svc = getResourceService();
        final Node container = createURI(getIdentifierPrefix() + svc.generateIdentifier());
        final Node resource = createURI(container.getURI() + "/resource");
        final Node other = createURI(container.getURI() + "/other");
        final Node deleted = createURI(container.getURI() + "/deleted");
        final Node missing = createURI(container.getURI() + "/missing");
        final Set<Triple> expected = Set.of(
                Triple.create(resource, DC.title, createLiteralString("A title")),
                Triple.create(resource, DC.title, createLiteralLang("Un titre", "fr")),
                Triple.create(resource, DC.date, createLiteralDT("2026-12-31", XSDDatatype.XSDdate)),
                Triple.create(resource, DC.date, createURI(SUBJECT1)));

        final DatasetGraph dataset = DatasetGraphFactory.create();
        expected.forEach(triple -> dataset.add(Quad.create(Trellis.PreferUserManaged, triple)));
        dataset.add(Trellis.PreferUserManaged, resource, DC.subject, createURI(SUBJECT1));
        dataset.add(Trellis.PreferUserManaged, createURI(resource.getURI() + "#part"), DC.title,
                createLiteralString("A part"));
        dataset.add(Trellis.PreferUserManaged, other, DC.title, createLiteralString("From another resource"));
        dataset.add(Trellis.PreferAudit, resource, DC.title, createLiteralString("Audit"));
        svc.create(Metadata.builder(resource).interactionModel(LDP.RDFSource).container(container).build(), dataset);
        createMember(container, createURI(getIdentifierPrefix()), LDP.BasicContainer, null);
        createMember(other, container, LDP.RDFSource, null);
        createMember(deleted, container, LDP.RDFSource, null);
        svc.delete(Metadata.builder(deleted).interactionModel(LDP.RDFSource).container(container).build());

        final List<Node> predicates = List.of(DC.title, DC.date);
        final List<Triple> properties = svc.getProperties(List.of(resource, deleted, missing), predicates);
        assertEquals(expected, Set.copyOf(properties), "Check the properties of one resource");
        assertEquals(expected.size(), properties.size(), "Check for duplicates");

        final Node title = createLiteralString("Member Test");
        assertEquals(Set.of(Triple.create(container, DC.title, title), Triple.create(other, DC.title, title)),
                Set.copyOf(svc.getProperties(List.of(container, other), predicates)),
                "Check the properties of several resources");
        assertEquals(List.of(), svc.getProperties(List.of(), predicates), "Check without resources");
        assertEquals(List.of(), svc.getProperties(List.of(resource), List.of()), "Check without predicates");
    }

    /**
     * Test storing the links that clients manage.
     */
    default void testLinkset() {
        final ResourceService svc = getResourceService();
        final Node root = createURI(getIdentifierPrefix());
        final Node identifier = createURI(getIdentifierPrefix() + svc.generateIdentifier());
        final String linkset = """
            {"linkset": [{"anchor": "https://example.com/a?b=c#d",
              "license": [{"href": "https://example.com/license", "hreflang": ["en", "fr"],
                "title": "A \\"quoted\\" \\\\ title\\nwith 'lines'",
                "title*": [{"value": "Größe 📄", "language": "de"}]}],
              "https://example.com/rel": [{"href": "https://example.com/1"}, {"href": "https://example.com/2"}]}]}
            """;
        final String other = """
            {"linkset": [{"anchor": "https://example.com/other", "next": [{"href": "https://example.com/3"}]}]}
            """;

        createMember(identifier, root, LDP.RDFSource, null);
        assertEquals(Optional.empty(), svc.get(identifier).getLinkset(), "Check a resource without links");

        storeLinkset(identifier, linkset);
        assertLinkset(linkset, identifier, "Check the stored links");
        final Resource res = svc.get(identifier);
        assertEquals(3L, res.stream(Trellis.PreferUserManaged).filter(q -> !q.getPredicate().equals(type)).count(),
                "Check that the links are not in the user-managed graph");
        assertTrue(res.stream(Trellis.PreferServerManaged).allMatch(q -> q.getPredicate().equals(type)),
                "Check that the links are not in the server-managed graph");

        svc.touch(identifier);
        assertLinkset(linkset, identifier, "Check that a new modification date keeps the links");
        svc.replace(Metadata.builder(svc.get(identifier)).build(), buildDataset(identifier, "Linkset", SUBJECT2));
        assertLinkset(linkset, identifier, "Check that metadata from the resource keeps the links");

        storeLinkset(identifier, other);
        assertLinkset(other, identifier, "Check the replaced links");
        storeLinkset(identifier, null);
        assertEquals(Optional.empty(), svc.get(identifier).getLinkset(), "Check the removed links");

        storeLinkset(identifier, linkset);
        svc.delete(Metadata.builder(svc.get(identifier)).build());
        createMember(identifier, root, LDP.RDFSource, null);
        assertEquals(Optional.empty(), svc.get(identifier).getLinkset(),
                "Check that a new resource does not have the links of a deleted one");

        final Node created = createURI(getIdentifierPrefix() + svc.generateIdentifier());
        svc.create(Metadata.builder(created).interactionModel(LDP.RDFSource).container(root).linkset(linkset).build(),
                buildDataset(created, "Linkset", SUBJECT1));
        assertLinkset(linkset, created, "Check the links of a new resource");
    }

    /**
     * Replace a resource, setting its links.
     * @param identifier the identifier of the resource
     * @param linkset the linkset, or null to remove the links
     */
    private void storeLinkset(final Node identifier, final String linkset) {
        getResourceService().replace(Metadata.builder(identifier).interactionModel(LDP.RDFSource)
                .container(createURI(getIdentifierPrefix())).linkset(linkset).build(),
                buildDataset(identifier, "Linkset", SUBJECT1));
    }

    /**
     * Check the links of a resource, without comparing how the JSON is formatted.
     * @param expected the expected linkset
     * @param identifier the identifier of the resource
     * @param message the message
     */
    private void assertLinkset(final String expected, final Node identifier, final String message) {
        assertEquals(Optional.of(JSON.parse(expected)),
                getResourceService().get(identifier).getLinkset().map(JSON::parse), message);
    }

    /**
     * Get the identifiers of one page of members.
     * @param container the container
     * @param after the last member of the previous page, or null for the first page
     * @param limit the maximum number of members
     * @return the identifiers
     */
    private List<Node> getMemberIdentifiers(final Node container, final Node after, final int limit) {
        return getResourceService().getMembers(container, after, limit).stream().map(ContainerMember::identifier)
            .toList();
    }

    /**
     * Create a resource in a container.
     * @param identifier the identifier of the resource
     * @param container the identifier of the container
     * @param ldpType the LDP type
     * @param binary the binary metadata, or null if there is none
     */
    private void createMember(final Node identifier, final Node container, final Node ldpType,
            final BinaryMetadata binary) {
        getResourceService().create(Metadata.builder(identifier).interactionModel(ldpType).container(container)
                .binary(binary).build(), buildDataset(identifier, "Member Test", SUBJECT1));
    }

    /**
     * Test identifier generation.
     */
    default void testIdentifierGeneration() {
        final int size = 1000;
        final Set<String> identifiers = generate(getResourceService()::generateIdentifier).limit(size).collect(toSet());
        assertEquals(size, identifiers.size(), "Check the uniqueness of the identifier generator");
    }

    /**
     * Check a Trellis Resource.
     * @param res the Resource
     * @param identifier the identifier
     * @param ldpType the LDP type
     * @param time an instant before which the resource shouldn't exist
     * @param dataset a dataset to compare against
     * @return a stream of testable assertions
     */
    default Stream<Executable> checkResource(final Resource res, final Node identifier, final Node ldpType,
            final Instant time, final DatasetGraph dataset) {
        return Stream.of(
                () -> assertTrue(LDP.Container.equals(ldpType) ? LDP.BasicContainer.equals(res.getInteractionModel()) ||
                                 LDP.Container.equals(res.getInteractionModel()) :
                                 res.getInteractionModel().equals(ldpType), "Check the interaction model"),
                () -> assertEquals(identifier, res.getIdentifier(), "Check the identifier"),
                () -> assertFalse(res.getModified().isBefore(time), "Check the modification time (1)"),
                () -> assertFalse(res.getModified().isAfter(now()), "Check the modification time (2)"),
                () -> assertFalse(res.hasMetadata(Trellis.PreferAccessControl), "Check for an ACL"),
                () -> assertEquals(LDP.NonRDFSource.equals(ldpType), res.getBinaryMetadata().isPresent(),
                                   "Check Binary"),
                () -> assertEquals(asList(LDP.DirectContainer, LDP.IndirectContainer).contains(ldpType),
                       res.getMembershipResource().isPresent(), "Check ldp:membershipResource"),
                () -> assertEquals(asList(LDP.DirectContainer, LDP.IndirectContainer).contains(ldpType),
                       res.getMemberRelation().isPresent() || res.getMemberOfRelation().isPresent(),
                       "Check ldp:hasMemberRelation or ldp:isMemberOfRelation"),
                () -> assertEquals(asList(LDP.DirectContainer, LDP.IndirectContainer).contains(ldpType),
                       res.getInsertedContentRelation().isPresent(), "Check ldp:insertedContentRelation"),
                () -> res.stream(Trellis.PreferUserManaged).filter(q -> !q.getPredicate().equals(type)).forEach(q ->
                        assertTrue(dataset.contains(q))));
    }

    /**
     * Build a dataset with the audit quads for an activity on a resource.
     *
     * @param resource the resource IRI
     * @param activity the activity type
     * @return a new dataset
     */
    default DatasetGraph buildAuditDataset(final Node resource, final Node activity) {
        final Node audit = createURI(TRELLIS_BNODE_PREFIX + getResourceService().generateIdentifier());
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferAudit, resource, PROV.wasGeneratedBy, audit);
        dataset.add(Trellis.PreferAudit, audit, type, PROV.Activity);
        dataset.add(Trellis.PreferAudit, audit, type, activity);
        dataset.add(Trellis.PreferAudit, audit, PROV.atTime,
                createLiteralDT(now().toString(), XSDDatatype.XSDdateTime));
        return dataset;
    }

    /**
     * Build a dataset.
     * @param resource the resource IRI
     * @param title a title
     * @param subject a subject
     * @return a new dataset
     */
    default DatasetGraph buildDataset(final Node resource, final String title, final String subject) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        dataset.add(Trellis.PreferUserManaged, resource, DC.title, createLiteralString(title));
        dataset.add(Trellis.PreferUserManaged, resource, DC.subject, createURI(subject));
        dataset.add(Trellis.PreferUserManaged, resource, DC.type, SKOS.Concept.asNode());
        return dataset;
    }
}

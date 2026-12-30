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
package org.trellisldp.aws;

import static java.time.Instant.parse;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.Quad;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Resource;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

class S3MementoServiceTest {

    private static final Node identifier = createURI(TRELLIS_DATA_PREFIX + "container/resource");
    private static final Node container = createURI(TRELLIS_DATA_PREFIX + "container/");
    private static final Instant time1 = parse("2026-01-01T00:00:00Z");
    private static final Instant time2 = parse("2026-02-01T00:00:00Z");
    private static final Instant time3 = parse("2026-03-01T00:00:00.5Z");

    private InMemoryS3Client client;
    private S3MementoService service;

    @BeforeEach
    void setUp() {
        client = new InMemoryS3Client();
        service = createService(client, true);
    }

    @Test
    void testPutAndGet() {
        final Quad title = Quad.create(Trellis.PreferUserManaged, identifier, DC.title, createLiteralString("A"));
        final Quad acl = Quad.create(Trellis.PreferAccessControl, identifier, ACL.mode, ACL.Read);
        service.put(mockResource(time1, LDP.RDFSource, title, acl));

        assertTrue(client.contains("mementos/container/resource?version=" + time1.getEpochSecond()));
        assertEquals("application/n-quads",
                client.contentType("mementos/container/resource?version=" + time1.getEpochSecond()));

        final Resource memento = service.get(identifier, time1);
        assertEquals(identifier, memento.getIdentifier());
        assertEquals(LDP.RDFSource, memento.getInteractionModel());
        assertEquals(time1, memento.getModified());
        assertEquals(Optional.of(container), memento.getContainer());
        assertEquals(Set.of(Trellis.PreferAccessControl), memento.getMetadataGraphNames());
        assertFalse(memento.getBinaryMetadata().isPresent());
        assertFalse(memento.getMembershipResource().isPresent());
        try (final Stream<Quad> quads = memento.stream()) {
            final List<Quad> all = quads.toList();
            assertTrue(all.contains(title));
            assertTrue(all.contains(acl));
            assertTrue(all.contains(Quad.create(Trellis.PreferServerManaged, identifier,
                            type, LDP.RDFSource)));
        }
    }

    @Test
    void testWithoutLdpType() {
        service.put(mockResource(time1, LDP.RDFSource));
        try (final Stream<Quad> quads = createService(client, false).get(identifier, time1).stream()) {
            assertEquals(0, quads.count());
        }
    }

    @Test
    void testBinaryAndMembership() {
        final Node binary = createURI("s3://bucket/binary");
        final Node member = createURI(TRELLIS_DATA_PREFIX + "member");
        final Resource resource = mockResource(time1, LDP.IndirectContainer);
        when(resource.getBinaryMetadata()).thenReturn(Optional.of(BinaryMetadata.builder(binary)
                    .mimeType("image/png").size(5L).build()));
        when(resource.getMembershipResource()).thenReturn(Optional.of(member));
        when(resource.getMemberRelation()).thenReturn(Optional.of(DC.relation));
        when(resource.getMemberOfRelation()).thenReturn(Optional.of(DC.isPartOf));
        when(resource.getInsertedContentRelation()).thenReturn(Optional.of(DC.subject));
        service.put(resource);

        final Resource memento = service.get(identifier, time1);
        assertEquals(LDP.IndirectContainer, memento.getInteractionModel());
        assertEquals(Optional.of(binary), memento.getBinaryMetadata().map(BinaryMetadata::getIdentifier));
        assertEquals(Optional.of("image/png"), memento.getBinaryMetadata().flatMap(BinaryMetadata::getMimeType));
        assertEquals(Optional.of(5L), memento.getBinaryMetadata().flatMap(BinaryMetadata::getSize));
        assertEquals(Optional.of(member), memento.getMembershipResource());
        assertEquals(Optional.of(DC.relation), memento.getMemberRelation());
        assertEquals(Optional.of(DC.isPartOf), memento.getMemberOfRelation());
        assertEquals(Optional.of(DC.subject), memento.getInsertedContentRelation());
        assertTrue(memento.getMetadataGraphNames().isEmpty());
    }

    @Test
    void testMementos() {
        assertTrue(service.mementos(identifier).isEmpty());
        assertEquals(MISSING_RESOURCE, service.get(identifier, time1));

        service.put(mockResource(time1, LDP.RDFSource));
        service.put(mockResource(time2, LDP.RDFSource));
        service.put(mockResource(time3, LDP.RDFSource));
        // a child resource and a sibling with a common prefix are not Mementos of this resource
        service.put(mockResource(createURI(identifier.getURI() + "/child"), time1));
        service.put(mockResource(createURI(identifier.getURI() + "2"), time1));

        assertEquals(List.of(time1, time2, time3.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)),
                List.copyOf(service.mementos(identifier)));

        // Before the first Memento: the first one
        assertEquals(time1, service.get(identifier, parse("2025-01-01T00:00:00Z")).getModified());
        // Between Mementos: the earlier one
        assertEquals(time2, service.get(identifier, parse("2026-02-15T00:00:00Z")).getModified());
        // After the last Memento: the last one
        assertEquals(time3, service.get(identifier, parse("2027-01-01T00:00:00Z")).getModified());
    }

    @Test
    void testPutMissingResource() {
        assertDoesNotThrow(() -> service.put(MISSING_RESOURCE));
        assertDoesNotThrow(() -> service.put(Resource.SpecialResources.DELETED_RESOURCE));
    }

    @Test
    void testInvalidIdentifier() {
        final Node other = createURI("https://example.com/resource");
        assertThrows(IllegalArgumentException.class, () -> service.mementos(other));
    }

    @Test
    void testS3Error() {
        final S3Client failing = mock(S3Client.class);
        when(failing.headObject(org.mockito.ArgumentMatchers.any(HeadObjectRequest.class)))
            .thenThrow(S3Exception.builder().statusCode(403).message("Forbidden").build());
        final S3MementoService other = createService(failing, true);
        assertThrows(S3Exception.class, () -> other.get(identifier, time1));
    }

    @Test
    void testResourceDefaults() {
        final S3Resource resource = new S3Resource(client, "mementos", "prefix/a/b?version=1", Map.of(),
                "prefix/", true);
        assertEquals(createURI(TRELLIS_DATA_PREFIX + "a/b"), resource.getIdentifier());
        assertEquals(LDP.Resource, resource.getInteractionModel());
        assertNotNull(resource.getModified());
        assertFalse(resource.getContainer().isPresent());
        assertTrue(resource.getMetadataGraphNames().isEmpty());
    }

    @Test
    void testResourceMixedCaseMetadata() {
        // Objects written with the AWS SDK v1 used mixed-case keys
        final S3Resource resource = new S3Resource(client, "mementos", "a?version=1",
                Map.of("trellis.interactionModel", LDP.BasicContainer.getURI(), "trellis.hasACL", "true"),
                "", true);
        assertEquals(LDP.BasicContainer, resource.getInteractionModel());
        assertEquals(Set.of(Trellis.PreferAccessControl), resource.getMetadataGraphNames());
    }

    private static S3MementoService createService(final S3Client client, final boolean includeLdpType) {
        return new S3MementoService(client, "mementos", Optional.of("mementos/"), includeLdpType);
    }

    private static Resource mockResource(final Instant time, final Node model, final Quad... quads) {
        final Resource resource = mockResource(identifier, time);
        when(resource.getInteractionModel()).thenReturn(model);
        when(resource.stream()).thenAnswer(inv -> Stream.of(quads));
        return resource;
    }

    private static Resource mockResource(final Node id, final Instant time) {
        final Resource resource = mock(Resource.class);
        when(resource.getIdentifier()).thenReturn(id);
        when(resource.getModified()).thenReturn(time);
        when(resource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(resource.getContainer()).thenReturn(Optional.of(container));
        when(resource.stream()).thenAnswer(inv -> Stream.empty());
        return resource;
    }
}

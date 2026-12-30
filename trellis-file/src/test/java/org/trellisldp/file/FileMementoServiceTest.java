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
package org.trellisldp.file;

import static java.time.Instant.now;
import static java.time.Instant.parse;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Resource;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Test a file-based memento service.
 */
class FileMementoServiceTest {

    @AfterAll
    static void cleanUp() throws IOException {
        final File dir = new File(FileMementoServiceTest.class.getResource("/versions").getFile()).getParentFile();
        for (final String name : List.of("versions2", "versions3")) {
            final File vDir = new File(dir, name);
            if (vDir.exists()) {
                try (final Stream<Path> paths = Files.walk(vDir.toPath())) {
                    for (final Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(path);
                    }
                }
            }
        }
    }

    @Test
    void testPutThenDelete() {
        final File dir = new File(getClass().getResource("/versions").getFile());
        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = dir.getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.includeLdpType = true;
        svc.enabled = true;
        svc.init();
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "another-resource");
        final Node root = createURI(TRELLIS_DATA_PREFIX);
        final Instant time = parse("2019-08-16T14:21:01Z");

        final Resource mockResource = mock(Resource.class);

        when(mockResource.getIdentifier()).thenReturn(identifier);
        when(mockResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockResource.getModified()).thenReturn(time);
        when(mockResource.getContainer()).thenReturn(of(root));
        when(mockResource.getBinaryMetadata()).thenReturn(empty());
        when(mockResource.getMembershipResource()).thenReturn(empty());
        when(mockResource.getMemberOfRelation()).thenReturn(empty());
        when(mockResource.getMemberRelation()).thenReturn(empty());
        when(mockResource.getInsertedContentRelation()).thenReturn(empty());
        when(mockResource.stream()).thenAnswer(inv -> Stream.of(
                    Quad.create(Trellis.PreferUserManaged, identifier, DC.title, createLiteralString("Title"))));

        svc.put(mockResource);

        final Resource res = svc.get(identifier, time);
        assertEquals(identifier, res.getIdentifier());
        assertEquals(time, res.getModified());

        // Delete a different time, memento should still be present
        svc.delete(identifier, time.plusSeconds(100));
        assertEquals(identifier, svc.get(identifier, time).getIdentifier());

        // Delete the actual memento, memento should now be gone
        svc.delete(identifier, time);
        assertEquals(MISSING_RESOURCE, svc.get(identifier, time));
    }

    @Test
    void testPutMissingResource() {
        final FileMementoService svc = enabledService();
        assertTrue(svc.isEnabled());
        assertDoesNotThrow(() -> svc.put(MISSING_RESOURCE));
        assertDoesNotThrow(() -> svc.put(DELETED_RESOURCE));
    }

    @Test
    void testUnreadableMementoFiles() throws IOException {
        final FileMementoService svc = enabledService();
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "damaged-resource");
        final Instant time = parse("2019-08-16T14:21:01Z");
        final File resourceDir = FileUtils.getResourceDirectory(new File(svc.directoryPath), identifier, "SHA-256");
        assertTrue(resourceDir.mkdirs() || resourceDir.isDirectory());
        Files.createFile(new File(resourceDir, time.getEpochSecond() + ".nq").toPath());
        Files.createFile(new File(resourceDir, "notes.nq").toPath());

        assertEquals(Set.of(time), svc.mementos(identifier), "Unexpected memento list!");
        assertEquals(MISSING_RESOURCE, svc.get(identifier, time), "Empty memento file should be missing!");
    }

    private static FileMementoService enabledService() {
        final File dir = new File(FileMementoServiceTest.class.getResource("/versions").getFile()).getParentFile();
        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = new File(dir, "versions3").getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.includeLdpType = true;
        svc.enabled = true;
        svc.init();
        return svc;
    }

    @Test
    void testPutDisabled() {
        final File dir = new File(getClass().getResource("/versions").getFile());
        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = dir.getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.init();
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "another-resource");
        final Instant time = parse("2019-08-16T14:21:01Z");

        final Resource mockResource = mock(Resource.class);

        when(mockResource.getModified()).thenReturn(time);

        svc.put(mockResource);

        final Resource res = svc.get(identifier, time);
        assertEquals(MISSING_RESOURCE, res);
        assertDoesNotThrow(() -> svc.delete(identifier, time));
        assertFalse(svc.isEnabled());
    }

    @Test
    void testPutBinary() {
        final File dir = new File(getClass().getResource("/versions").getFile());
        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = dir.getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.includeLdpType = true;
        svc.enabled = true;
        svc.init();

        final Node identifier = createURI("trellis:data/a-binary");
        final Node binaryId = createURI("file:binary");
        final Node root = createURI("trellis:data/");
        final Instant time = now();
        final String mimeType = "text/plain";

        final Resource mockResource = mock(Resource.class);

        when(mockResource.getIdentifier()).thenReturn(identifier);
        when(mockResource.getInteractionModel()).thenReturn(LDP.NonRDFSource);
        when(mockResource.getModified()).thenReturn(time);
        when(mockResource.getContainer()).thenReturn(of(root));
        when(mockResource.stream()).thenAnswer(inv -> Stream.of(
                    Quad.create(Trellis.PreferUserManaged, identifier, DC.title, createLiteralString("Title")),
                    Quad.create(Trellis.PreferServerManaged, identifier, DC.isPartOf, root)));
        when(mockResource.getBinaryMetadata())
            .thenReturn(of(BinaryMetadata.builder(binaryId).mimeType(mimeType).size(5L).build()));
        when(mockResource.getMemberOfRelation()).thenReturn(empty());
        when(mockResource.getMemberRelation()).thenReturn(empty());
        when(mockResource.getMembershipResource()).thenReturn(empty());
        when(mockResource.getInsertedContentRelation()).thenReturn(empty());

        svc.put(mockResource);

        final Resource res = svc.get(identifier, time);
        assertEquals(identifier, res.getIdentifier());
        assertEquals(time, res.getModified());
        assertEquals(LDP.NonRDFSource, res.getInteractionModel());
        assertEquals(of(root), res.getContainer());
        assertTrue(res.getBinaryMetadata().isPresent());
        res.getBinaryMetadata().ifPresent(b -> {
            assertEquals(binaryId, b.getIdentifier());
            assertEquals(of(mimeType), b.getMimeType());
            assertEquals(of(5L), b.getSize());
        });
        assertFalse(res.getMemberOfRelation().isPresent());
        assertFalse(res.getMemberRelation().isPresent());
        assertFalse(res.getMembershipResource().isPresent());
        assertFalse(res.getInsertedContentRelation().isPresent());
        assertEquals(1L, res.stream(Trellis.PreferUserManaged).count());
    }

    @Test
    void testPutIndirectContainer() {
        final File dir = new File(getClass().getResource("/versions").getFile());
        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = dir.getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.includeLdpType = true;
        svc.enabled = true;
        svc.init();

        final Node identifier = createURI("trellis:data/a-resource");
        final Node member = createURI("trellis:data/membership-resource");
        final Node root = createURI("trellis:data/");
        final Instant time = now();

        final Resource mockResource = mock(Resource.class);

        when(mockResource.getIdentifier()).thenReturn(identifier);
        when(mockResource.getInteractionModel()).thenReturn(LDP.IndirectContainer);
        when(mockResource.getModified()).thenReturn(time);
        when(mockResource.getContainer()).thenReturn(of(root));
        when(mockResource.stream()).thenAnswer(inv -> Stream.of(
                    Quad.create(Trellis.PreferUserManaged, identifier, DC.title, createLiteralString("Title")),
                    Quad.create(Trellis.PreferServerManaged, identifier, DC.isPartOf, root)));
        when(mockResource.getBinaryMetadata()).thenReturn(empty());
        when(mockResource.getMemberOfRelation()).thenReturn(of(DC.isPartOf));
        when(mockResource.getMemberRelation()).thenReturn(of(LDP.member));
        when(mockResource.getMembershipResource()).thenReturn(of(member));
        when(mockResource.getInsertedContentRelation()).thenReturn(of(FOAF.primaryTopic.asNode()));

        svc.put(mockResource);

        final Resource res = svc.get(identifier, time);
        assertEquals(identifier, res.getIdentifier());
        assertEquals(time, res.getModified());
        assertEquals(LDP.IndirectContainer, res.getInteractionModel());
        assertEquals(of(DC.isPartOf), res.getMemberOfRelation());
        assertEquals(of(LDP.member), res.getMemberRelation());
        assertEquals(of(member), res.getMembershipResource());
        assertEquals(of(FOAF.primaryTopic.asNode()), res.getInsertedContentRelation());
        assertEquals(of(root), res.getContainer());
        assertFalse(res.getBinaryMetadata().isPresent());
        assertEquals(1L, res.stream(Trellis.PreferUserManaged).count());
    }

    @Test
    void testListNonExistent() {
        final File dir = new File(getClass().getResource("/versions").getFile());
        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = dir.getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.includeLdpType = true;
        svc.enabled = true;
        svc.init();

        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "nonexistent");

        assertTrue(dir.exists(), "Resource directory doesn't exist!");
        assertTrue(dir.isDirectory(), "Invalid resource directory!");
        assertTrue(svc.mementos(identifier).isEmpty(),
                "Resource directory isn't empty!");
        assertEquals(MISSING_RESOURCE, svc.get(identifier, now()),
                "Wrong response for missing resource!");
    }

    @Test
    void testListNone() {
        final File dir = new File(getClass().getResource("/versions").getFile());

        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = dir.getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.includeLdpType = true;
        svc.enabled = true;
        svc.init();

        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "empty");

        assertTrue(dir.exists(), "Resource directory doesn't exist!");
        assertTrue(dir.isDirectory(), "Invalid resource directory!");
        assertEquals(MISSING_RESOURCE, svc.get(identifier, now()),
                "Wrong response for missing resource!");
        assertTrue(svc.mementos(identifier).isEmpty(),
                "Memento list isn't empty!");
    }

    @Test
    void testNewVersionSystem() {
        final Node identifier = createURI(TRELLIS_DATA_PREFIX + "resource");
        final File dir = new File(getClass().getResource("/versions").getFile()).getParentFile();
        assertTrue(dir.exists(), "Resource directory doesn't exist!");
        assertTrue(dir.isDirectory(), "Invalid resource directory!");
        final File versionDir = new File(dir, "versions2");
        assertFalse(versionDir.exists(), "Version directory already exists!");

        final FileMementoService svc = new FileMementoService();
        svc.directoryPath = versionDir.getAbsolutePath();
        svc.algorithm = "SHA-256";
        svc.includeLdpType = true;
        svc.enabled = true;
        svc.init();

        assertTrue(svc.mementos(identifier).isEmpty(),
                "Memento list isn't empty!");
        final File file = new File(getClass().getResource("/resource.nq").getFile());
        assertTrue(file.exists(), "Memento resource doesn't exist!");
        final Resource res = new FileResource(identifier, file, true);
        svc.put(res);

        assertEquals(1L, svc.mementos(identifier).size(),
                "Incorrect count of Mementos!");
        svc.put(res, res.getModified().plusSeconds(10));
        assertEquals(2L, svc.mementos(identifier).size(),
                "Incorrect count of Mementos!");
    }
}

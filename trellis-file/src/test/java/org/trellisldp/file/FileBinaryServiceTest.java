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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.security.SecureRandom;

import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.RDF;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.DefaultIdentifierService;
import org.trellisldp.api.IdentifierService;
import org.trellisldp.api.RDFFactory;

/**
 * Test the file-based binary service.
 */
class FileBinaryServiceTest {

    private static final String TEST_DOC = "test.txt";

    private static final RDF rdf = RDFFactory.getInstance();

    private final String directory = new File(FileBinaryService.class.getResource("/" + TEST_DOC).getPath())
        .getParent();

    private final IRI file = rdf.createIRI("file:///" + TEST_DOC);

    private final IdentifierService idService = new DefaultIdentifierService();

    private FileBinaryService service;

    @BeforeEach
    void setUp() {
        service = new FileBinaryService();
        service.basePath = directory;
        service.hierarchy = 3;
        service.length = 2;
        service.idService = idService;
        service.init();
    }

    @Test
    void testFilePurge() {
        final IRI fileIRI = rdf.createIRI("file:///" + randomFilename());
        final InputStream inputStream = new ByteArrayInputStream("Some data".getBytes(UTF_8));
        assertDoesNotThrow(() -> service.setContent(BinaryMetadata.builder(fileIRI).build(), inputStream),
                "setContent didn't complete cleanly!");
        assertEquals("Some data", uncheckedToString(service.get(fileIRI).getContent()),
                "incorrect value for getContent!");
        assertDoesNotThrow(() -> service.purgeContent(fileIRI),
                "purgeContent didn't complete cleanly!");
        assertDoesNotThrow(() -> service.purgeContent(fileIRI),
                "purgeContent (2) didn't complete cleanly!");
    }

    @Test
    void testIdSupplier() {
        final IRI identifier = rdf.createIRI("https://example.com/resource");
        assertTrue(service.generateIdentifier(identifier).startsWith("file:///"), "Identifier has incorrect prefix!");
        assertNotEquals(service.generateIdentifier(identifier), service.generateIdentifier(identifier),
                "Identifiers are not unique!");
    }

    @Test
    void testFileContent() throws IOException {
        try (final InputStream input = FileBinaryService.class.getResourceAsStream("/test.txt")) {
            final String doc = uncheckedToString(input);
            assertNotNull(doc);
            assertEquals(doc, FileBinaryServiceTest.uncheckedToString(service.get(file).getContent()),
                            "Incorrect content when fetching from a file!");
        }
    }

    @Test
    void testFileContentSegment() {
        assertEquals(" test", FileBinaryServiceTest.uncheckedToString(service.get(file).getContent(1, 5)),
                "Incorrect segment when fetching from a file!");
        assertEquals("ocu", FileBinaryServiceTest.uncheckedToString(service.get(file).getContent(8, 10)),
                "Incorrect segment when fetching from a file!");
    }

    @Test
    void testFileSize() {
        assertEquals(new File(directory, TEST_DOC).length(), service.get(file).size(), "Incorrect size of a file!");
    }

    @Test
    void testGetFileSizeError() {
        final Binary binary = service.get(rdf.createIRI("file:///" + randomFilename()));
        assertThrows(UncheckedIOException.class, binary::size, "Fetching the size of a missing file should fail!");
    }

    @Test
    void testFileContentSegmentBeyond() {
        assertEquals("", FileBinaryServiceTest.uncheckedToString(service.get(file).getContent(1000, 1005)),
                "Incorrect out-of-range segment when fetching from a file!");
    }

    @Test
    void testSetFileContent() {
        final String contents = "A new file";
        final IRI fileIRI = rdf.createIRI("file:///" + randomFilename());
        final InputStream inputStream = new ByteArrayInputStream(contents.getBytes(UTF_8));
        assertDoesNotThrow(() -> service.setContent(BinaryMetadata.builder(fileIRI).build(), inputStream),
                "Setting content didn't complete cleanly!");
        assertEquals(contents, FileBinaryServiceTest.uncheckedToString(service.get(fileIRI).getContent()),
                "Fetching new content returned incorrect value!");
    }

    @Test
    void testGetFileContentError() {
        final IRI fileIRI = rdf.createIRI("file:///" + randomFilename());

        final Binary binary = service.get(fileIRI);
        assertThrows(UncheckedIOException.class, binary::getContent,
                "Fetching from invalid file should have thrown an exception!");
    }

    @Test
    void testGetFileSegmentError() {
        final IRI fileIRI = rdf.createIRI("file:///" + randomFilename());

        final Binary binary = service.get(fileIRI);
        assertThrows(UncheckedIOException.class, () -> binary.getContent(0, 4),
                "Fetching binary segment from invalid file should have thrown an exception!");
    }

    @Test
    void testSetFileContentError() {
        final InputStream throwingMockInputStream = mock(InputStream.class, inv -> {
                throw new IOException("Expected error");
        });
        final IRI fileIRI = rdf.createIRI("file:///" + randomFilename());
        final BinaryMetadata metadata = BinaryMetadata.builder(fileIRI).build();
        assertThrows(UncheckedIOException.class, () -> service.setContent(metadata, throwingMockInputStream),
                "There should have been an error with the input stream!");
    }

    @Test
    void testGetFileSkipContentError() {
        final IRI fileIRI = rdf.createIRI("file:///" + randomFilename());
        final Binary binary = service.get(fileIRI);
        assertThrows(UncheckedIOException.class, () -> binary.getContent(10, 20),
                "There should have been an error with the input stream!");
    }

    @Test
    void testBadIdentifier() {
        final IRI badIRI = rdf.createIRI("http://example.com/");
        assertThrows(IllegalArgumentException.class, () -> service.get(badIRI),
                "Shouldn't be able to fetch content from a bad IRI!");
    }

    static String uncheckedToString(final InputStream is) {
        try {
            return new String(is.readAllBytes(), UTF_8);
        } catch (final IOException ex) {
            return null;
        }
    }

    static String randomFilename() {
        final SecureRandom random = new SecureRandom();
        final String filename = new BigInteger(50, random).toString(32);
        return filename + ".json";
    }
}

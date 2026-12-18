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

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.util.Optional;

import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.RDF;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.DefaultIdentifierService;
import org.trellisldp.api.RDFFactory;

class S3BinaryServiceTest {

    private static final RDF rdf = RDFFactory.getInstance();
    private static final String CONTENT = "A sample binary file.";

    private InMemoryS3Client client;
    private S3BinaryService service;

    @BeforeEach
    void setUp() {
        client = new InMemoryS3Client();
        service = new S3BinaryService(client, new DefaultIdentifierService(), "binaries", Optional.of("trellis/"));
    }

    @Test
    void testRoundTrip() throws IOException {
        final IRI identifier = rdf.createIRI(service.generateIdentifier(rdf.createIRI("trellis:data/resource")));
        assertTrue(identifier.getIRIString().startsWith("s3://"));
        final String key = "trellis/" + identifier.getIRIString().substring("s3://".length());

        service.setContent(BinaryMetadata.builder(identifier).mimeType("text/plain").build(), resource());
        assertTrue(client.contains(key));
        assertEquals("text/plain", client.contentType(key));

        final Binary binary = service.get(identifier);
        try (final InputStream input = binary.getContent()) {
            assertEquals(CONTENT, new String(input.readAllBytes()));
        }
        try (final InputStream input = binary.getContent(2, 7)) {
            assertEquals("sample", new String(input.readAllBytes()));
        }
        assertEquals(CONTENT.length(), binary.size());

        service.purgeContent(identifier);
        assertFalse(client.contains(key));
    }

    @Test
    void testNoMimeType() {
        final IRI identifier = rdf.createIRI("s3://bucket/binary");
        service.setContent(BinaryMetadata.builder(identifier).build(), resource());
        assertNull(client.contentType("trellis/bucket/binary"));
    }

    @Test
    void testInvalidIdentifier() {
        final IRI identifier = rdf.createIRI("file:///binary");
        assertThrows(IllegalArgumentException.class, () -> service.get(identifier));
        assertThrows(IllegalArgumentException.class, () -> service.purgeContent(identifier));
    }

    @Test
    void testNullStream() {
        final BinaryMetadata metadata = BinaryMetadata.builder(rdf.createIRI("s3://bucket/binary")).build();
        assertThrows(NullPointerException.class, () -> service.setContent(metadata, null));
    }

    private static InputStream resource() {
        return S3BinaryServiceTest.class.getResourceAsStream("/file.txt");
    }

    @Test
    void testMultipartUpload() throws IOException {
        final S3BinaryService multipart = new S3BinaryService(client, new DefaultIdentifierService(), "binaries",
                Optional.empty(), 8);
        for (final int length : new int[] {7, 8, 16, CONTENT.length()}) {
            final IRI identifier = rdf.createIRI("s3://bucket/multipart-" + length);
            final String content = CONTENT.substring(0, length);
            multipart.setContent(BinaryMetadata.builder(identifier).mimeType("text/plain").build(),
                    new ByteArrayInputStream(content.getBytes()));
            assertEquals("text/plain", client.contentType("bucket/multipart-" + length));
            try (final InputStream input = multipart.get(identifier).getContent()) {
                assertEquals(content, new String(input.readAllBytes()), "Check content of length " + length);
            }
        }
        assertFalse(client.hasPendingUploads());
    }

    @Test
    void testMultipartUploadAborted() {
        final S3BinaryService multipart = new S3BinaryService(client, new DefaultIdentifierService(), "binaries",
                Optional.empty(), 8);
        final BinaryMetadata metadata = BinaryMetadata.builder(rdf.createIRI("s3://bucket/failure")).build();
        final InputStream failing = new SequenceInputStream(new ByteArrayInputStream(CONTENT.getBytes()),
                new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("Expected failure");
                    }
                });
        assertThrows(UncheckedIOException.class, () -> multipart.setContent(metadata, failing));
        assertFalse(client.contains("bucket/failure"));
        assertFalse(client.hasPendingUploads());
    }
}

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

import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.Test;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;

class InMemoryBinaryServiceTest {

    private final BinaryService testService = new InMemoryBinaryService();

    @Test
    void storeAndRetrieve() throws IOException {
        final String uuid = testService.generateIdentifier(createURI("https://example.com/resource"));
        final Node id = createURI(uuid);
        final BinaryMetadata metadata = BinaryMetadata.builder(id).mimeType("mime/type").build();
        final byte[] answer = new byte[] { 1, 2, 3 };
        final InputStream stream = new ByteArrayInputStream(answer);
        testService.setContent(metadata, stream);
        final Binary binary = testService.get(id);
        final byte[] result;
        try (InputStream bytes = binary.getContent()) {
            result = bytes.readAllBytes();
        }
        assertArrayEquals(answer, result);
    }

    @Test
    void storeAndRetrievePart() throws IOException {
        final String uuid = testService.generateIdentifier(createURI("https://example.com/resource"));
        final Node id = createURI(uuid);
        final BinaryMetadata metadata = BinaryMetadata.builder(id).mimeType("mime/type").build();
        final byte[] fullAnswer = new byte[] { 1, 2, 3 };
        final InputStream stream = new ByteArrayInputStream(fullAnswer);
        testService.setContent(metadata, stream);
        final Binary binary = testService.get(id);
        final byte[] result;
        try (InputStream bytes = binary.getContent(0, 1)) {
            result = bytes.readAllBytes();
        }
        final byte[] answer = new byte[] { 1, 2 };
        assertArrayEquals(answer, result);
        assertEquals(3, binary.size());
        try (InputStream bytes = binary.getContent(1, 10)) {
            assertArrayEquals(new byte[] { 2, 3 }, bytes.readAllBytes(), "A segment past the end is truncated");
        }
        try (InputStream bytes = binary.getContent(5, 10)) {
            assertArrayEquals(new byte[0], bytes.readAllBytes(), "A segment beyond the end is empty");
        }
    }
}

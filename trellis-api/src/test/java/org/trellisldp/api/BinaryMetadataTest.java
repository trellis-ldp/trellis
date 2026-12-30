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
package org.trellisldp.api;

import static java.util.Collections.singletonMap;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.Test;

/**
 * @author acoburn
 */
class BinaryMetadataTest {

    private final Node identifier = createURI("trellis:data/resource");

    @Test
    void testBinaryMetadata() {
        final String mimeType = "text/plain";
        final Map<String, List<String>> hints = singletonMap("key", List.of("val1", "val2"));
        final BinaryMetadata binary = BinaryMetadata.builder(identifier).mimeType(mimeType).size(5L).hints(hints)
            .build();
        assertEquals(identifier, binary.getIdentifier(), "Identifier did not match");
        assertEquals(of(mimeType), binary.getMimeType(), "MimeType did not match");
        assertEquals(of(5L), binary.getSize(), "Size did not match");
        assertEquals(hints, binary.getHints(), "hints did not match");
    }

    @Test
    void testBinaryMetadataWithOptionalArgs() {
        final BinaryMetadata binary = BinaryMetadata.builder(identifier).build();
        assertEquals(identifier, binary.getIdentifier(), "Identifier did not match");
        assertFalse(binary.getMimeType().isPresent(), "MimeType was not absent");
        assertFalse(binary.getSize().isPresent(), "Size was not absent");
        assertTrue(binary.getHints().isEmpty(), "Hints are not empty!");
    }
}

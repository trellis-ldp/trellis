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
package org.trellisldp.http.impl;

import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;

class BinaryContentTest {

    private static final int SIZE = 20_000;
    private static final Node IDENTIFIER = createURI("file:///binary");
    private static final BinaryMetadata BINARY = BinaryMetadata.builder(IDENTIFIER).mimeType("text/plain")
        .hints(Map.of("key", List.of("value"))).build();

    private final BinaryService service = mock(BinaryService.class);

    static Stream<Arguments> readers() {
        return Stream.<Reader>of(
                InputStream::readAllBytes,
                input -> input.transferTo(OutputStream.nullOutputStream()),
                input -> {
                    while (input.read() >= 0) {
                        // Read one byte at a time
                    }
                },
                input -> {
                    input.skipNBytes(5);
                    input.readAllBytes();
                },
                input -> {
                    assertFalse(input.markSupported());
                    input.readNBytes(5);
                    input.readAllBytes();
                }).map(Arguments::of);
    }

    @ParameterizedTest
    @MethodSource("readers")
    void testSize(final Reader reader) {
        doAnswer(inv -> {
            reader.read(inv.getArgument(1));
            return null;
        }).when(service).setContent(any(), any());

        final AtomicReference<BinaryMetadata> stored = new AtomicReference<>();
        BinaryContent.store(service, BINARY, new ByteArrayInputStream(new byte[SIZE]), stored::set);
        assertEquals(Optional.of((long) SIZE), stored.get().getSize());
        assertEquals(IDENTIFIER, stored.get().getIdentifier());
        assertEquals(BINARY.getMimeType(), stored.get().getMimeType());
        assertEquals(BINARY.getHints(), stored.get().getHints());
        verify(service, never()).purgeContent(any());
    }

    @Test
    void testEmptyContent() {
        final AtomicReference<BinaryMetadata> stored = new AtomicReference<>();
        BinaryContent.store(service, BINARY, InputStream.nullInputStream(), stored::set);
        assertEquals(Optional.of(0L), stored.get().getSize());
    }

    @Test
    void testContentFailure() {
        final IllegalStateException error = new IllegalStateException("Expected");
        doThrow(error).when(service).setContent(any(), any());
        assertSame(error, assertThrows(IllegalStateException.class, () -> BinaryContent.store(service, BINARY,
                        InputStream.nullInputStream(), binary -> fail("The resource should not be stored"))));
        verify(service).purgeContent(IDENTIFIER);
    }

    @Test
    void testResourceAndPurgeFailure() {
        final IllegalStateException error = new IllegalStateException("Expected");
        final IllegalStateException purge = new IllegalStateException("Purge");
        doThrow(purge).when(service).purgeContent(any());
        assertSame(error, assertThrows(IllegalStateException.class, () -> BinaryContent.store(service, BINARY,
                        InputStream.nullInputStream(), binary -> {
                            throw error;
                        })));
        assertArrayEquals(new Throwable[] {purge}, error.getSuppressed());
        final InOrder order = inOrder(service);
        order.verify(service).setContent(any(), any());
        order.verify(service).purgeContent(IDENTIFIER);
    }

    @FunctionalInterface
    interface Reader {
        void read(InputStream input) throws IOException;
    }
}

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

import static java.util.Arrays.copyOfRange;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.commons.rdf.api.IRI;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;

/**
 * A {@link BinaryService} that stores its contents in memory, for testing.
 */
public class InMemoryBinaryService implements BinaryService {


    private static final AtomicLong serviceCounter = new AtomicLong();

    private final long serviceNumber = serviceCounter.getAndIncrement();

    private final String idPrefix = getClass().getSimpleName() + "-" + serviceNumber + ":";

    private final AtomicLong idCounter = new AtomicLong();

    private final Map<IRI, Binary> data = new ConcurrentHashMap<>();

    @Override
    public Binary get(final IRI identifier) {
        return data.get(identifier);
    }

    @Override
    public void setContent(final BinaryMetadata meta, final InputStream bytes) {
        try {
            final InMemoryBinary binary = new InMemoryBinary(bytes);
            data.put(meta.getIdentifier(), binary);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void purgeContent(final IRI identifier) {
        data.remove(identifier);
    }

    @Override
    public String generateIdentifier(final IRI identifier) {
        return idPrefix + idCounter.getAndIncrement();
    }

    private static final class InMemoryBinary implements Binary {

        private final byte[] data;

        /**
         * Create an in-memory binary object.
         *
         * @implNote The provided {@link InputStream} is consumed in the constructor of this object
         */
        private InMemoryBinary(final InputStream data) throws IOException {
            this.data = data.readAllBytes();
        }

        @Override
        public InputStream getContent() {
            return new ByteArrayInputStream(data);
        }

        @Override
        public InputStream getContent(final long from, final long to) {
            // to is inclusive; a segment beyond the end of the data is truncated
            final int start = (int) Math.min(from, data.length);
            final int end = (int) Math.min(to + 1, data.length);
            return new ByteArrayInputStream(copyOfRange(data, start, Math.max(start, end)));
        }

        @Override
        public long size() {
            return data.length;
        }
    }
}

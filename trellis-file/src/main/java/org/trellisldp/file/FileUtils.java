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

import static java.io.File.separator;
import static java.lang.System.lineSeparator;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.Files.newBufferedWriter;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;
import static java.util.Objects.requireNonNull;
import static java.util.stream.IntStream.range;
import static java.util.stream.Stream.empty;
import static java.util.stream.Stream.of;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.riot.out.NodeFmtLib.strNT;
import static org.apache.jena.riot.tokens.TokenizerText.fromString;
import static org.apache.jena.sparql.core.Quad.create;
import static org.apache.jena.sparql.core.Quad.defaultGraphIRI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.vocabulary.Trellis.PreferServerManaged;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.riot.tokens.Token;
import org.apache.jena.sparql.core.Quad;
import org.slf4j.Logger;
import org.trellisldp.api.Resource;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;

/**
 * File-based utilities.
 */
public final class FileUtils {

    private static final Logger LOGGER = getLogger(FileUtils.class);

    private static final String SEP = " ";

    /**
     * The length of the CRC directory partition.
     */
    public static final int LENGTH = 2;
    public static final int MAX = 3;

    /**
     * Get a directory for a given resource identifier.
     * @param baseDirectory the base directory
     * @param identifier a resource identifier
     * @param algorithm the digest algorithm
     * @return a directory
     */
    public static File getResourceDirectory(final File baseDirectory, final Node identifier, final String algorithm) {
        requireNonNull(baseDirectory, "The baseDirectory may not be null!");
        requireNonNull(identifier, "The identifier may not be null!");
        requireNonNull(algorithm, "The algorithm may not be null!");
        final String id = identifier.getURI();
        final StringJoiner joiner = new StringJoiner(separator);
        final CRC32 hasher = new CRC32();
        hasher.update(id.getBytes(UTF_8));
        final String intermediate = Long.toHexString(hasher.getValue());

        range(0, intermediate.length() / LENGTH).limit(MAX)
            .forEach(i -> joiner.add(intermediate.substring(i * LENGTH, (i + 1) * LENGTH)));

        try {
            joiner.add(HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(id.getBytes(UTF_8))));
        } catch (final NoSuchAlgorithmException ex) {
            throw new IllegalArgumentException("Unsupported digest algorithm: " + algorithm, ex);
        }
        return new File(baseDirectory, joiner.toString());
    }

    /**
     * Parse a string into a stream of Quads.
     * @param line the line of text
     * @return the Quad
     */
    public static Stream<Quad> parseQuad(final String line) {
        final List<Token> tokens = new ArrayList<>();
        fromString(line).forEachRemaining(tokens::add);

        final List<Node> nodes = tokens.stream().filter(Token::isNode).map(Token::asNode).filter(Objects::nonNull)
            .toList();

        if (nodes.size() == 3) {
            return of(create(defaultGraphIRI, nodes.get(0), nodes.get(1), nodes.get(2)));
        } else if (nodes.size() == 4) {
            return of(create(nodes.get(3), nodes.get(0), nodes.get(1), nodes.get(2)));
        } else {
            LOGGER.debug("Skipping invalid data value: {}", line);
            return empty();
        }
    }

    /**
     * Filter any server-managed triples from the resource stream.
     * @param quad the quad
     * @param includeLdpType whether to include the LDP type
     * @return true if the quad should be kept, false otherwise
     */
    public static boolean filterServerManagedQuads(final Quad quad, final boolean includeLdpType) {
        if (PreferServerManaged.equals(quad.getGraph())) {
            return quad.getPredicate().equals(type) && includeLdpType;
        }
        return true;
    }

    /**
     * Try to delete a file if it exists or throw an unchecked exception.
     * @param path the file path
     * @return true if the file existed and was deleted; false otherwise
     */
    public static boolean uncheckedDeleteIfExists(final Path path) {
        try {
            return Files.deleteIfExists(path);
        } catch (final IOException ex) {
            throw new UncheckedIOException("Error deleting file", ex);
        }
    }

    /**
     * Fetch a stream of files in the provided directory path.
     * @param path the directory path
     * @return a stream of filenames
     */
    public static Stream<Path> uncheckedList(final Path path) {
        try {
            return Files.list(path);
        } catch (final IOException ex) {
            throw new UncheckedIOException("Error fetching file list", ex);
        }
    }

    /**
     * Write a Memento to a particular resource directory.
     * @param resourceDir the resource directory
     * @param resource the resource
     * @param time the time for the memento
     */
    public static void writeMemento(final File resourceDir, final Resource resource,
            final Instant time) {
        final Path target = getNquadsFile(resourceDir, time).toPath();
        // Write to a temporary file first, so that readers never see a partially written memento
        final Path tmp;
        try {
            tmp = Files.createTempFile(resourceDir.toPath(), target.getFileName().toString(), ".tmp");
        } catch (final IOException ex) {
            throw new UncheckedIOException(
                            "Error writing resource version for " + resource.getIdentifier().getURI(), ex);
        }

        try {
            writeQuads(tmp, resource);
            Files.move(tmp, target, REPLACE_EXISTING, ATOMIC_MOVE);
        } catch (final IOException ex) {
            uncheckedDeleteIfExists(tmp);
            throw new UncheckedIOException(
                            "Error writing resource version for " + resource.getIdentifier().getURI(), ex);
        }
    }

    private static void writeQuads(final Path path, final Resource resource) throws IOException {
        try (final BufferedWriter writer = newBufferedWriter(path, UTF_8, CREATE, WRITE, TRUNCATE_EXISTING)) {

            try (final Stream<String> quads = generateServerManaged(resource).map(FileUtils::serializeQuad)) {
                final Iterator<String> lineIter = quads.iterator();
                while (lineIter.hasNext()) {
                    writer.write(lineIter.next() + lineSeparator());
                }
            }

            try (final Stream<String> quads = resource.stream().filter(FileUtils::notServerManaged)
                    .map(FileUtils::serializeQuad)) {
                final Iterator<String> lineiter = quads.iterator();
                while (lineiter.hasNext()) {
                    writer.write(lineiter.next() + lineSeparator());
                }
            }
        }
    }

    /**
     * Get a bounded inputstream.
     * @param stream the input stream
     * @param from the byte from which to start
     * @param to the last byte to read, inclusive
     * @throws IOException if an error occurs when skipping forward
     * @return the bounded inputstream
     */
    public static InputStream getBoundedStream(final InputStream stream, final long from, final long to)
            throws IOException {
        final long skipped = stream.skip(from);
        LOGGER.debug("Skipped {} bytes", skipped);
        return new BoundedInputStream(stream, to - from + 1);
    }

    /**
     * An input stream that reads at most a fixed number of bytes from another stream.
     */
    private static final class BoundedInputStream extends FilterInputStream {
        private long remaining;

        BoundedInputStream(final InputStream stream, final long limit) {
            super(stream);
            this.remaining = limit;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            final int value = super.read();
            if (value >= 0) {
                remaining--;
            }
            return value;
        }

        @Override
        public int read(final byte[] buffer, final int offset, final int length) throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            final int count = super.read(buffer, offset, (int) Math.min(length, remaining));
            if (count > 0) {
                remaining -= count;
            }
            return count;
        }

        @Override
        public long skip(final long count) throws IOException {
            final long skipped = super.skip(Math.min(count, remaining));
            remaining -= skipped;
            return skipped;
        }

        @Override
        public int available() throws IOException {
            return (int) Math.min(super.available(), remaining);
        }

        @Override
        public boolean markSupported() {
            return false;
        }
    }

    /**
     * Serialize an RDF Quad.
     * @param quad the quad
     * @return a serialization of the quad
     */
    public static String serializeQuad(final Quad quad) {
        final String triple = strNT(quad.getSubject()) + SEP + strNT(quad.getPredicate()) + SEP
            + strNT(quad.getObject()) + SEP;
        return quad.getGraph() == null || quad.isDefaultGraph() ? triple + "." : triple + strNT(quad.getGraph()) + " .";
    }

    /**
     * Get the nquads file for a given moment in time.
     * @param dir the directory
     * @param time the time
     * @return the file
     */
    public static File getNquadsFile(final File dir, final Instant time) {
        return new File(dir, time.getEpochSecond() + ".nq");
    }

    private static Stream<Quad> generateServerManaged(final Resource resource) {
        final List<Quad> quads = new ArrayList<>();

        quads.add(Quad.create(PreferServerManaged, resource.getIdentifier(), type, resource.getInteractionModel()));
        quads.add(Quad.create(PreferServerManaged, resource.getIdentifier(), DC.modified,
                    createLiteralDT(resource.getModified().toString(), XSDDatatype.XSDdateTime)));

        resource.getBinaryMetadata().ifPresent(b -> {
            quads.add(Quad.create(PreferServerManaged, resource.getIdentifier(), DC.hasPart, b.getIdentifier()));
            b.getMimeType().map(mimeType -> Quad.create(PreferServerManaged, b.getIdentifier(), DC.format,
                createLiteralString(mimeType))).ifPresent(quads::add);
            b.getSize().map(size -> Quad.create(PreferServerManaged, b.getIdentifier(), DC.extent,
                createLiteralDT(size.toString(), XSDDatatype.XSDlong))).ifPresent(quads::add);
        });

        resource.getContainer()
            .map(iri -> Quad.create(PreferServerManaged, resource.getIdentifier(), DC.isPartOf, iri))
            .ifPresent(quads::add);

        resource.getMemberOfRelation()
            .map(iri -> Quad.create(PreferServerManaged, resource.getIdentifier(), LDP.isMemberOfRelation, iri))
            .ifPresent(quads::add);

        resource.getMemberRelation()
            .map(iri -> Quad.create(PreferServerManaged, resource.getIdentifier(), LDP.hasMemberRelation, iri))
            .ifPresent(quads::add);

        resource.getMembershipResource()
            .map(iri -> Quad.create(PreferServerManaged, resource.getIdentifier(), LDP.membershipResource, iri))
            .ifPresent(quads::add);

        resource.getInsertedContentRelation()
            .map(iri -> Quad.create(PreferServerManaged, resource.getIdentifier(), LDP.insertedContentRelation, iri))
            .ifPresent(quads::add);

        return quads.stream();
    }

    private static boolean notServerManaged(final Quad quad) {
        return !PreferServerManaged.equals(quad.getGraph());
    }

    private FileUtils() {
        // prevent instantiation
    }
}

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

import static java.util.Objects.requireNonNull;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.createIRI;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.TrellisUtils;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

/**
 * A Memento of a Trellis resource, stored as an N-Quads object in S3.
 *
 * <p>
 * The resource's properties are kept in the object's user metadata; its RDF content is the body of the object.
 * S3 returns user metadata keys in lower case, so the keys are matched without regard to case.
 */
public class S3Resource implements Resource {

    /** The user metadata key for the interaction model. */
    public static final String INTERACTION_MODEL = "trellis.interactionmodel";
    /** The user metadata key for the modification date. */
    public static final String MODIFIED = "trellis.modified";
    /** The user metadata key for the parent container. */
    public static final String CONTAINER = "trellis.container";
    /** The user metadata key that marks the resource as having an ACL. */
    public static final String HAS_ACL = "trellis.hasacl";
    /** The user metadata key for the membership resource. */
    public static final String MEMBERSHIP_RESOURCE = "trellis.membershipresource";
    /** The user metadata key for the member relation. */
    public static final String MEMBER_RELATION = "trellis.hasmemberrelation";
    /** The user metadata key for the member-of relation. */
    public static final String MEMBER_OF_RELATION = "trellis.ismemberofrelation";
    /** The user metadata key for the inserted content relation. */
    public static final String INSERTED_CONTENT_RELATION = "trellis.insertedcontentrelation";
    /** The user metadata key for the location of the binary content. */
    public static final String BINARY_LOCATION = "trellis.binarylocation";
    /** The user metadata key for the MIME type of the binary content. */
    public static final String BINARY_TYPE = "trellis.binarymimetype";
    /** The user metadata key for the size of the binary content in bytes. */
    public static final String BINARY_SIZE = "trellis.binarysize";
    /** The user metadata key for the comma-separated list of metadata graphs. */
    public static final String METADATA_GRAPHS = "trellis.metadatagraphs";

    static final String VERSION_SEPARATOR = "?version=";


    private final S3Client client;
    private final String bucketName;
    private final String key;
    private final String prefix;
    private final Map<String, String> metadata;
    private final boolean includeLdpType;

    /**
     * Create a Trellis resource from an S3 object.
     *
     * @param client the S3 client
     * @param bucketName the bucket name
     * @param key the object key
     * @param metadata the user metadata of the object
     * @param prefix the key prefix for the bucket
     * @param includeLdpType whether to add an rdf:type triple for the interaction model
     */
    public S3Resource(final S3Client client, final String bucketName, final String key,
            final Map<String, String> metadata, final String prefix, final boolean includeLdpType) {
        this.client = requireNonNull(client, "S3 client may not be null!");
        this.bucketName = requireNonNull(bucketName, "bucket name may not be null!");
        this.key = requireNonNull(key, "key may not be null!");
        this.prefix = requireNonNull(prefix, "prefix may not be null!");
        this.metadata = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        this.metadata.putAll(requireNonNull(metadata, "metadata may not be null!"));
        this.includeLdpType = includeLdpType;
    }

    @Override
    public Node getIdentifier() {
        final String path = key.startsWith(prefix) ? key.substring(prefix.length()) : key;
        final int index = path.lastIndexOf(VERSION_SEPARATOR);
        return createIRI(TRELLIS_DATA_PREFIX + (index >= 0 ? path.substring(0, index) : path));
    }

    @Override
    public Instant getModified() {
        return value(MODIFIED).map(Instant::parse).orElseGet(Instant::now);
    }

    @Override
    public Node getInteractionModel() {
        return iri(INTERACTION_MODEL).orElse(LDP.Resource);
    }

    @Override
    public Optional<Node> getContainer() {
        return iri(CONTAINER);
    }

    @Override
    public Optional<Node> getMembershipResource() {
        return iri(MEMBERSHIP_RESOURCE);
    }

    @Override
    public Optional<Node> getMemberRelation() {
        return iri(MEMBER_RELATION);
    }

    @Override
    public Optional<Node> getMemberOfRelation() {
        return iri(MEMBER_OF_RELATION);
    }

    @Override
    public Optional<Node> getInsertedContentRelation() {
        return iri(INSERTED_CONTENT_RELATION);
    }

    @Override
    public Set<Node> getMetadataGraphNames() {
        if (metadata.containsKey(HAS_ACL)) {
            return Set.of(Trellis.PreferAccessControl);
        }
        return value(METADATA_GRAPHS).map(graphs -> Arrays.stream(graphs.split(",")).filter(g -> !g.isEmpty())
                .map(TrellisUtils::createIRI).collect(toUnmodifiableSet())).orElseGet(Set::of);
    }

    @Override
    public Optional<BinaryMetadata> getBinaryMetadata() {
        return iri(BINARY_LOCATION).map(location -> BinaryMetadata.builder(location)
                .mimeType(metadata.get(BINARY_TYPE)).size(value(BINARY_SIZE).map(Long::valueOf).orElse(null)).build());
    }

    @Override
    public Stream<Quad> stream() {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try (final InputStream input = client.getObject(GetObjectRequest.builder().bucket(bucketName).key(key)
                    .build())) {
            RDFParser.source(input).lang(Lang.NQUADS).parse(dataset);
        } catch (final IOException ex) {
            throw new UncheckedIOException("Error reading Memento from S3: " + key, ex);
        }
        final Stream<Quad> quads = dataset.stream();
        if (includeLdpType) {
            return Stream.concat(quads, Stream.of(Quad.create(Trellis.PreferServerManaged, getIdentifier(),
                            type, getInteractionModel())));
        }
        return quads;
    }

    private Optional<String> value(final String name) {
        return ofNullable(metadata.get(name));
    }

    private Optional<Node> iri(final String name) {
        return value(name).map(TrellisUtils::createIRI);
    }
}

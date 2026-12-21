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

import static java.time.temporal.ChronoUnit.SECONDS;
import static java.util.Collections.unmodifiableSortedSet;
import static java.util.Objects.requireNonNull;
import static java.util.Spliterators.spliteratorUnknownSize;
import static java.util.stream.Collectors.joining;
import static java.util.stream.StreamSupport.stream;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.Quad;
import org.apache.jena.commonsrdf.JenaCommonsRDF;
import org.apache.jena.graph.Node;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.Resource;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;

/**
 * A {@link MementoService} that stores each Memento as an N-Quads object in an S3 bucket.
 *
 * <p>
 * A Memento's key is the resource path, followed by {@code ?version=} and the Memento time in epoch seconds.
 */
@ApplicationScoped
@Alternative
@Priority(10)
public class S3MementoService implements MementoService {

    /** The configuration key for the S3 bucket that holds Mementos. */
    public static final String CONFIG_AWS_MEMENTO_BUCKET = "trellis.aws.memento-bucket";

    /** The configuration key for an optional key prefix for Mementos in the bucket. */
    public static final String CONFIG_AWS_MEMENTO_PATH_PREFIX = "trellis.aws.memento-path-prefix";

    /** The configuration key controlling whether Mementos include an rdf:type triple for the interaction model. */
    public static final String CONFIG_AWS_LDP_TYPE = "trellis.aws.ldp-type";

    private static final Logger LOGGER = getLogger(S3MementoService.class);
    private static final Set<String> IGNORE = Set.of(Trellis.PreferUserManaged.getIRIString(),
            Trellis.PreferServerManaged.getIRIString(), LDP.PreferContainment.getIRIString(),
            LDP.PreferMembership.getIRIString());
    private static final int NOT_FOUND = 404;

    private final S3Client client;
    private final String bucketName;
    private final String pathPrefix;
    private final boolean includeLdpType;

    /**
     * Create an S3-based Memento service.
     *
     * @param client the S3 client
     * @param bucketName the name of the bucket for Mementos
     * @param pathPrefix an optional key prefix for Mementos in the bucket
     * @param includeLdpType whether to include the LDP type in a Memento's RDF
     */
    @Inject
    public S3MementoService(final S3Client client,
            @ConfigProperty(name = CONFIG_AWS_MEMENTO_BUCKET) final String bucketName,
            @ConfigProperty(name = CONFIG_AWS_MEMENTO_PATH_PREFIX) final Optional<String> pathPrefix,
            @ConfigProperty(name = CONFIG_AWS_LDP_TYPE, defaultValue = "true") final boolean includeLdpType) {
        this.client = requireNonNull(client, "S3 client may not be null!");
        this.bucketName = requireNonNull(bucketName, "Bucket name may not be null!");
        this.pathPrefix = pathPrefix.orElse("");
        this.includeLdpType = includeLdpType;
        LOGGER.info("Storing Mementos in the S3 bucket {}", bucketName);
    }

    @Override
    public void put(final Resource resource) {
        if (resource.getIdentifier() == null || resource.getInteractionModel() == null
                || resource.getModified() == null) {
            LOGGER.debug("Skipping memento for an incomplete resource: {}", resource);
            return;
        }
        final Map<String, String> metadata = new HashMap<>();
        metadata.put(S3Resource.INTERACTION_MODEL, resource.getInteractionModel().getIRIString());
        metadata.put(S3Resource.MODIFIED, resource.getModified().toString());
        resource.getContainer().ifPresent(c -> metadata.put(S3Resource.CONTAINER, c.getIRIString()));
        resource.getBinaryMetadata().ifPresent(b -> {
            metadata.put(S3Resource.BINARY_LOCATION, b.getIdentifier().getIRIString());
            b.getMimeType().ifPresent(m -> metadata.put(S3Resource.BINARY_TYPE, m));
        });
        resource.getMembershipResource().ifPresent(m -> metadata.put(S3Resource.MEMBERSHIP_RESOURCE,
                    m.getIRIString()));
        resource.getMemberRelation().ifPresent(m -> metadata.put(S3Resource.MEMBER_RELATION, m.getIRIString()));
        resource.getMemberOfRelation().ifPresent(m -> metadata.put(S3Resource.MEMBER_OF_RELATION,
                    m.getIRIString()));
        resource.getInsertedContentRelation().ifPresent(m -> metadata.put(S3Resource.INSERTED_CONTENT_RELATION,
                    m.getIRIString()));

        final DatasetGraph dataset = DatasetGraphFactory.create();
        try (final Stream<Quad> quads = resource.stream()) {
            quads.map(JenaCommonsRDF::toJena).forEachOrdered(dataset::add);
        }
        metadata.put(S3Resource.METADATA_GRAPHS, stream(spliteratorUnknownSize(dataset.listGraphNodes(), 0), false)
                .filter(Node::isURI).map(Node::getURI).filter(g -> !IGNORE.contains(g)).sorted()
                .collect(joining(",")));

        final String key = getKey(resource.getIdentifier(), resource.getModified());
        // The dataset is already in memory, so serialize it directly rather than through a file
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        RDFDataMgr.write(output, dataset, Lang.NQUADS);
        client.putObject(PutObjectRequest.builder().bucket(bucketName).key(key)
                .contentType("application/n-quads").metadata(metadata).build(),
                RequestBody.fromBytes(output.toByteArray()));
    }

    @Override
    public Resource get(final IRI identifier, final Instant time) {
        final Instant mementoTime = time.truncatedTo(SECONDS);
        return fetch(getKey(identifier, mementoTime)).orElseGet(() -> nearest(identifier, mementoTime));
    }

    private Resource nearest(final IRI identifier, final Instant mementoTime) {
        LOGGER.debug("Fetching mementos for {}", identifier);
        final SortedSet<Instant> allMementos = mementos(identifier);
        if (allMementos.isEmpty()) {
            return MISSING_RESOURCE;
        }
        final SortedSet<Instant> possible = allMementos.headSet(mementoTime);
        // A time earlier than every Memento selects the first one (RFC 7089, Section 4.5.3)
        final Instant best = possible.isEmpty() ? allMementos.first() : possible.last();
        return fetch(getKey(identifier, best)).orElse(MISSING_RESOURCE);
    }

    @Override
    public SortedSet<Instant> mementos(final IRI identifier) {
        final SortedSet<Instant> versions = new TreeSet<>();
        final String keyPrefix = getKey(identifier);
        String token = null;
        ListObjectsV2Response result;
        do {
            result = client.listObjectsV2(ListObjectsV2Request.builder().bucket(bucketName).prefix(keyPrefix)
                    .delimiter("/").continuationToken(token).build());
            result.contents().stream().map(S3Object::key).map(key -> getInstant(keyPrefix, key))
                .flatMap(Optional::stream).forEach(versions::add);
            token = result.nextContinuationToken();
        } while (Boolean.TRUE.equals(result.isTruncated()));
        return unmodifiableSortedSet(versions);
    }

    private Optional<Resource> fetch(final String key) {
        try {
            final Map<String, String> metadata = client.headObject(HeadObjectRequest.builder().bucket(bucketName)
                    .key(key).build()).metadata();
            return Optional.of(new S3Resource(client, bucketName, key, metadata, pathPrefix, includeLdpType));
        } catch (final S3Exception ex) {
            if (ex.statusCode() == NOT_FOUND) {
                return Optional.empty();
            }
            throw ex;
        }
    }

    private static Optional<Instant> getInstant(final String keyPrefix, final String key) {
        try {
            return Optional.of(Instant.ofEpochSecond(Long.parseLong(key.substring(keyPrefix.length()))));
        } catch (final NumberFormatException ex) {
            LOGGER.warn("Ignoring S3 object with an unexpected key: {}", key);
            return Optional.empty();
        }
    }

    private String getKey(final IRI identifier) {
        requireNonNull(identifier, "Identifier may not be null!");
        final String id = identifier.getIRIString();
        if (!id.startsWith(TRELLIS_DATA_PREFIX)) {
            throw new IllegalArgumentException("Invalid resource identifier: " + identifier);
        }
        return pathPrefix + id.substring(TRELLIS_DATA_PREFIX.length()) + S3Resource.VERSION_SEPARATOR;
    }

    private String getKey(final IRI identifier, final Instant time) {
        return getKey(identifier) + time.truncatedTo(SECONDS).getEpochSecond();
    }
}

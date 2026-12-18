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
import static org.slf4j.LoggerFactory.getLogger;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.apache.commons.rdf.api.IRI;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.Binary;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.IdentifierService;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;

/**
 * A {@link BinaryService} implementation that stores LDP-NR resources as objects in an S3 bucket.
 *
 * <p>
 * Content is buffered in memory, one part at a time. Content that fits in a single part is stored with
 * one request; larger content is streamed to S3 as a multipart upload.
 */
@ApplicationScoped
@Alternative
@Priority(10)
public class S3BinaryService implements BinaryService {

    /** The configuration key for the S3 bucket that holds binaries. */
    public static final String CONFIG_AWS_BINARY_BUCKET = "trellis.aws.binary-bucket";

    /** The configuration key for an optional key prefix for binaries in the bucket. */
    public static final String CONFIG_AWS_BINARY_PATH_PREFIX = "trellis.aws.binary-path-prefix";

    static final String PREFIX = "s3://";

    /** The size of each part of a multipart upload: S3 requires at least 5 MiB for all but the last part. */
    static final int PART_SIZE = 8 * 1024 * 1024;

    private static final Logger LOGGER = getLogger(S3BinaryService.class);

    private final S3Client client;
    private final Supplier<String> idSupplier;
    private final String bucketName;
    private final String pathPrefix;
    private final int partSize;

    /**
     * Create an S3-based binary service.
     *
     * @param client the S3 client
     * @param idService the identifier service
     * @param bucketName the name of the bucket for binaries
     * @param pathPrefix an optional key prefix for binaries in the bucket
     */
    @Inject
    public S3BinaryService(final S3Client client, final IdentifierService idService,
            @ConfigProperty(name = CONFIG_AWS_BINARY_BUCKET) final String bucketName,
            @ConfigProperty(name = CONFIG_AWS_BINARY_PATH_PREFIX) final Optional<String> pathPrefix) {
        this(client, idService, bucketName, pathPrefix, PART_SIZE);
    }

    S3BinaryService(final S3Client client, final IdentifierService idService, final String bucketName,
            final Optional<String> pathPrefix, final int partSize) {
        this.client = requireNonNull(client, "S3 client may not be null!");
        this.idSupplier = idService.getSupplier(PREFIX);
        this.bucketName = requireNonNull(bucketName, "Bucket name may not be null!");
        this.pathPrefix = pathPrefix.orElse("");
        this.partSize = partSize;
        LOGGER.info("Storing binaries in the S3 bucket {}", bucketName);
    }

    @Override
    public Binary get(final IRI identifier) {
        return new S3Binary(client, bucketName, getKey(identifier));
    }

    @Override
    public void purgeContent(final IRI identifier) {
        client.deleteObject(DeleteObjectRequest.builder().bucket(bucketName).key(getKey(identifier)).build());
    }

    @Override
    public void setContent(final BinaryMetadata metadata, final InputStream stream) {
        requireNonNull(stream, "InputStream may not be null!");
        final String key = getKey(metadata.getIdentifier());
        LOGGER.debug("Setting binary content for {} at {}", metadata.getIdentifier(), key);
        try (final InputStream input = stream) {
            final byte[] first = input.readNBytes(partSize);
            if (first.length < partSize) {
                final PutObjectRequest.Builder req = PutObjectRequest.builder().bucket(bucketName).key(key);
                metadata.getMimeType().ifPresent(req::contentType);
                client.putObject(req.build(), RequestBody.fromBytes(first));
            } else {
                uploadParts(metadata, key, first, input);
            }
        } catch (final IOException ex) {
            throw new UncheckedIOException("Error while setting content for " + metadata.getIdentifier(), ex);
        }
    }

    @Override
    public String generateIdentifier(final IRI identifier) {
        return idSupplier.get();
    }

    private void uploadParts(final BinaryMetadata metadata, final String key, final byte[] first,
            final InputStream input) throws IOException {
        final CreateMultipartUploadRequest.Builder req = CreateMultipartUploadRequest.builder().bucket(bucketName)
            .key(key);
        metadata.getMimeType().ifPresent(req::contentType);
        final String uploadId = client.createMultipartUpload(req.build()).uploadId();
        try {
            final List<CompletedPart> parts = new ArrayList<>();
            byte[] part = first;
            while (part.length > 0) {
                final int number = parts.size() + 1;
                final String etag = client.uploadPart(UploadPartRequest.builder().bucket(bucketName).key(key)
                        .uploadId(uploadId).partNumber(number).build(), RequestBody.fromBytes(part)).eTag();
                parts.add(CompletedPart.builder().partNumber(number).eTag(etag).build());
                part = input.readNBytes(partSize);
            }
            client.completeMultipartUpload(CompleteMultipartUploadRequest.builder().bucket(bucketName).key(key)
                    .uploadId(uploadId).multipartUpload(CompletedMultipartUpload.builder().parts(parts).build())
                    .build());
        } catch (final IOException | RuntimeException ex) {
            client.abortMultipartUpload(AbortMultipartUploadRequest.builder().bucket(bucketName).key(key)
                    .uploadId(uploadId).build());
            throw ex;
        }
    }

    private String getKey(final IRI identifier) {
        requireNonNull(identifier, "Identifier may not be null!");
        final String id = identifier.getIRIString();
        if (id.startsWith(PREFIX)) {
            return pathPrefix + id.substring(PREFIX.length());
        }
        throw new IllegalArgumentException("Invalid S3 binary identifier: " + identifier);
    }
}

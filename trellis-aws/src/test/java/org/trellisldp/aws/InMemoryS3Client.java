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

import static java.util.stream.Collectors.toMap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;
import software.amazon.awssdk.services.s3.model.UploadPartResponse;

/**
 * A minimal in-memory S3 client for a single bucket.
 *
 * <p>
 * Like S3, it lower-cases user metadata keys. Listings return at most {@link #PAGE_SIZE} keys per page,
 * so that pagination is exercised. Multipart uploads are assembled from their parts on completion.
 */
class InMemoryS3Client implements S3Client {

    static final int PAGE_SIZE = 2;

    private record StoredObject(byte[] content, String contentType, Map<String, String> metadata) { }

    private record Upload(String contentType, Map<Integer, byte[]> parts) { }

    private final Map<String, StoredObject> objects = new ConcurrentHashMap<>();
    private final Map<String, Upload> uploads = new ConcurrentHashMap<>();

    boolean hasPendingUploads() {
        return !uploads.isEmpty();
    }

    boolean contains(final String key) {
        return objects.containsKey(key);
    }

    String contentType(final String key) {
        return objects.get(key).contentType();
    }

    @Override
    public PutObjectResponse putObject(final PutObjectRequest request, final RequestBody body) {
        try (final InputStream input = body.contentStreamProvider().newStream()) {
            final Map<String, String> metadata = request.metadata().entrySet().stream()
                .collect(toMap(e -> e.getKey().toLowerCase(Locale.ROOT), Map.Entry::getValue));
            objects.put(request.key(), new StoredObject(input.readAllBytes(), request.contentType(), metadata));
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return PutObjectResponse.builder().build();
    }

    @Override
    public CreateMultipartUploadResponse createMultipartUpload(final CreateMultipartUploadRequest request) {
        final String uploadId = UUID.randomUUID().toString();
        uploads.put(uploadId, new Upload(request.contentType(), new ConcurrentHashMap<>()));
        return CreateMultipartUploadResponse.builder().uploadId(uploadId).build();
    }

    @Override
    public UploadPartResponse uploadPart(final UploadPartRequest request, final RequestBody body) {
        try (final InputStream input = body.contentStreamProvider().newStream()) {
            uploads.get(request.uploadId()).parts().put(request.partNumber(), input.readAllBytes());
        } catch (final IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return UploadPartResponse.builder().eTag("etag-" + request.partNumber()).build();
    }

    @Override
    public CompleteMultipartUploadResponse completeMultipartUpload(final CompleteMultipartUploadRequest request) {
        final Upload upload = uploads.remove(request.uploadId());
        final ByteArrayOutputStream content = new ByteArrayOutputStream();
        for (final CompletedPart part : request.multipartUpload().parts()) {
            content.writeBytes(upload.parts().get(part.partNumber()));
        }
        objects.put(request.key(), new StoredObject(content.toByteArray(), upload.contentType(), Map.of()));
        return CompleteMultipartUploadResponse.builder().build();
    }

    @Override
    public AbortMultipartUploadResponse abortMultipartUpload(final AbortMultipartUploadRequest request) {
        uploads.remove(request.uploadId());
        return AbortMultipartUploadResponse.builder().build();
    }

    @Override
    public ResponseInputStream<GetObjectResponse> getObject(final GetObjectRequest request) {
        final StoredObject object = find(request.key());
        byte[] content = object.content();
        if (request.range() != null) {
            final String[] bounds = request.range().substring("bytes=".length()).split("-");
            final int to = Math.min(Integer.parseInt(bounds[1]), content.length - 1);
            content = Arrays.copyOfRange(content, Integer.parseInt(bounds[0]), to + 1);
        }
        return new ResponseInputStream<>(GetObjectResponse.builder().contentType(object.contentType()).build(),
                AbortableInputStream.create(new ByteArrayInputStream(content)));
    }

    @Override
    public HeadObjectResponse headObject(final HeadObjectRequest request) {
        final StoredObject object = find(request.key());
        return HeadObjectResponse.builder().contentType(object.contentType()).metadata(object.metadata())
                .contentLength((long) object.content().length).build();
    }

    @Override
    public DeleteObjectResponse deleteObject(final DeleteObjectRequest request) {
        objects.remove(request.key());
        return DeleteObjectResponse.builder().build();
    }

    @Override
    public ListObjectsV2Response listObjectsV2(final ListObjectsV2Request request) {
        final TreeMap<String, StoredObject> sorted = new TreeMap<>(objects);
        final String start = request.continuationToken() != null ? request.continuationToken() : request.prefix();
        final var keys = sorted.tailMap(start, request.continuationToken() == null).keySet().stream()
            .filter(key -> key.startsWith(request.prefix()))
            .filter(key -> key.indexOf('/', request.prefix().length()) < 0).limit(PAGE_SIZE + 1L).toList();
        final boolean truncated = keys.size() > PAGE_SIZE;
        final var page = truncated ? keys.subList(0, PAGE_SIZE) : keys;
        return ListObjectsV2Response.builder().isTruncated(truncated)
            .nextContinuationToken(truncated ? page.get(PAGE_SIZE - 1) : null)
            .contents(page.stream().map(key -> S3Object.builder().key(key).build()).toList()).build();
    }

    @Override
    public String serviceName() {
        return "s3";
    }

    @Override
    public void close() {
        // nothing to close
    }

    private StoredObject find(final String key) {
        final StoredObject object = objects.get(key);
        if (object == null) {
            throw (AwsServiceException) NoSuchKeyException.builder().statusCode(404).message("Not found: " + key)
                .build();
        }
        return object;
    }
}

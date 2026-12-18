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

import java.io.InputStream;

import org.trellisldp.api.Binary;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;

/**
 * A Trellis binary implementation, based on an S3 data storage layer.
 */
public class S3Binary implements Binary {

    private final S3Client client;
    private final String bucketName;
    private final String key;

    /**
     * Create an S3-based Binary object.
     *
     * @param client the S3 client
     * @param bucketName the bucket name
     * @param key the object key
     */
    public S3Binary(final S3Client client, final String bucketName, final String key) {
        this.client = requireNonNull(client, "S3 client may not be null!");
        this.bucketName = requireNonNull(bucketName, "bucket name may not be null!");
        this.key = requireNonNull(key, "key may not be null!");
    }

    @Override
    public InputStream getContent() {
        return client.getObject(request().build());
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Both bounds are inclusive, as in an HTTP byte range.
     */
    @Override
    public InputStream getContent(final long from, final long to) {
        return client.getObject(request().range("bytes=" + from + "-" + to).build());
    }

    @Override
    public long size() {
        return client.headObject(HeadObjectRequest.builder().bucket(bucketName).key(key).build()).contentLength();
    }

    private GetObjectRequest.Builder request() {
        return GetObjectRequest.builder().bucket(bucketName).key(key);
    }
}

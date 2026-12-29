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

import static jakarta.ws.rs.core.Response.Status.PARTIAL_CONTENT;
import static jakarta.ws.rs.core.Response.Status.REQUESTED_RANGE_NOT_SATISFIABLE;
import static jakarta.ws.rs.core.Response.status;
import static org.trellisldp.http.HttpConstants.CONTENT_RANGE;
import static org.trellisldp.http.HttpConstants.IF_RANGE;
import static org.trellisldp.http.impl.HttpUtils.checkIfRange;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import jakarta.ws.rs.core.StreamingOutput;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;

import org.trellisldp.api.Binary;
import org.trellisldp.http.Range;
import org.trellisldp.http.TrellisRequest;

/**
 * Adds the content of a binary to a response.
 */
public final class BinaryContent {

    /**
     * Add the binary content, applying any Range header as defined by RFC 9110, Section 14.
     *
     * <p>
     * A satisfiable range yields a 206 (Partial Content) response with a Content-Range header; an unsatisfiable
     * one, a 416 (Range Not Satisfiable) response. The full content is sent if there is no single byte range,
     * if an If-Range validator does not match or if the content is empty.
     *
     * <p>
     * The content is opened now, so that a storage error is reported with a proper error response, and it is
     * streamed when the response body is written.
     *
     * @param builder the response builder
     * @param request the request
     * @param binary the binary
     * @param etag the resource etag
     * @param modified the resource modification date, if known
     * @return the response builder
     */
    public static ResponseBuilder addEntity(final ResponseBuilder builder, final TrellisRequest request,
            final Binary binary, final EntityTag etag, final Instant modified) {
        final InputStream in = openStream(builder, request, binary, etag, modified);
        return builder.entity((StreamingOutput) out -> copy(in, out));
    }

    private static InputStream openStream(final ResponseBuilder builder, final TrellisRequest request,
            final Binary binary, final EntityTag etag, final Instant modified) {
        final Range range = request.getRange();
        if (range != null && checkIfRange(request.getHeaders().getFirst(IF_RANGE), etag, modified)) {
            final long size = binary.size();
            if (size > 0) {
                final Range segment = range.resolve(size).orElseThrow(() -> new ClientErrorException(
                            status(REQUESTED_RANGE_NOT_SATISFIABLE).header(CONTENT_RANGE, "bytes */" + size).build()));
                builder.status(PARTIAL_CONTENT)
                    .header(CONTENT_RANGE, "bytes " + segment.first() + "-" + segment.last() + "/" + size);
                return binary.getContent(segment.first(), segment.last());
            }
        }
        return binary.getContent();
    }

    private static void copy(final InputStream from, final OutputStream to) throws IOException {
        if (from != null) {
            from.transferTo(to);
            from.close();
        } else {
            throw new InternalServerErrorException("Invalid data stream");
        }
    }

    private BinaryContent() {
        // prevent instantiation
    }
}

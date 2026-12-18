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

import java.io.InputStream;

/**
 * The non-RDF content of an LDP NonRDFSource.
 *
 */
public interface Binary {

    /**
     * @return the content of this {@link Binary}
     */
    InputStream getContent();

    /**
     * Get a segment of the content.
     *
     * <p>
     * A {@code to} position beyond the end of the content is treated as the final byte.
     *
     * @param from the position of the first byte of the segment, counting from zero
     * @param to the position of the last byte of the segment, inclusive
     * @return content from {@code from} to {@code to} inclusive
     */
    InputStream getContent(long from, long to);

    /**
     * Get the size of the content.
     *
     * @return the length of the content, in bytes
     */
    long size();

}

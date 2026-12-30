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
package org.trellisldp.lws;

import java.io.OutputStream;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.ObjectWriteContext;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.core.json.JsonFactory;

/**
 * The parts that the JSON documents of LWS have in common.
 */
final class Json {

    /** The JSON-LD context of LWS, which is also the profile of a container listing. */
    static final String LWS_CONTEXT = "https://www.w3.org/ns/lws/v1";

    private static final JsonFactory FACTORY = JsonFactory.builder().disable(StreamWriteFeature.AUTO_CLOSE_TARGET)
        .build();

    /**
     * Create a JSON generator.
     *
     * @param output the output stream, which is not closed with the generator
     * @return the generator
     */
    static JsonGenerator createGenerator(final OutputStream output) {
        return FACTORY.createGenerator(ObjectWriteContext.empty(), output);
    }

    private Json() {
        // Prevent instantiation
    }
}

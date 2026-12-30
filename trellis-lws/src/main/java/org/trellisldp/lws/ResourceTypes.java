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

import static org.trellisldp.http.impl.HttpUtils.ldpResourceTypes;

import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.trellisldp.vocabulary.LDP;

/**
 * The types in the Link headers of requests and responses.
 *
 * <p>LWS has its own types for containers and for other resources, which may be removed from the specification. They
 * are only used in Link headers, and only this class knows about them: everywhere else, a resource has an LDP type.
 */
final class ResourceTypes {

    private static final String LWS_CONTAINER = "https://www.w3.org/ns/lws#Container";
    private static final String LWS_DATA_RESOURCE = "https://www.w3.org/ns/lws#DataResource";

    /**
     * Replace the LWS name for a container with the LDP name.
     *
     * @param type a type from a request
     * @return the LDP type, or the same value if it is any other type
     */
    static String toLdpType(final String type) {
        return LWS_CONTAINER.equals(type) ? LDP.BasicContainer.getURI() : type;
    }

    /**
     * Get all of the types of a resource to include in a response.
     *
     * @param model the LDP type of the resource
     * @return the types
     */
    static Stream<String> getTypes(final Node model) {
        final String lwsType = LDP.BasicContainer.equals(model) ? LWS_CONTAINER : LWS_DATA_RESOURCE;
        return Stream.concat(Stream.of(lwsType), ldpResourceTypes(model).map(Node::getURI));
    }

    private ResourceTypes() {
        // prevent instantiation
    }
}

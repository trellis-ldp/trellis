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

import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.trellisldp.vocabulary.LDP;

/**
 * The types in the Link headers of requests and responses.
 *
 * <p>LWS has its own types for containers and for other resources, which may be removed from the specification. They
 * are only used in Link headers and in container listings: everywhere else, a resource has an LDP type.
 *
 * <p>LWS does not distinguish between RDF and other content, so the LDP types for that are only used in the storage
 * layer, where every data resource is an {@code ldp:NonRDFSource}. Clients never see these types.
 */
final class ResourceTypes {

    static final String LWS_NAMESPACE = "https://www.w3.org/ns/lws#";
    static final String LWS_DATA_RESOURCE = LWS_NAMESPACE + "DataResource";
    private static final String LWS_CONTAINER = LWS_NAMESPACE + "Container";
    private static final Set<Node> INTERNAL_TYPES = Set.of(LDP.RDFSource, LDP.NonRDFSource);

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
        return Stream.concat(Stream.of(lwsType), getLdpTypes(model).map(Node::getURI));
    }

    /**
     * Get the LDP types of a resource that clients can see.
     *
     * @param model the LDP type of the resource in the storage layer
     * @return the types
     */
    static Stream<Node> getLdpTypes(final Node model) {
        return ldpResourceTypes(model).filter(Predicate.not(INTERNAL_TYPES::contains));
    }

    /**
     * Check whether only the server can give this type to a resource.
     *
     * @param type the type
     * @return true if this is an LWS or an LDP type
     */
    static boolean isReserved(final String type) {
        return type.startsWith(LWS_NAMESPACE) || type.startsWith(LDP.getNamespace());
    }

    private ResourceTypes() {
        // prevent instantiation
    }
}

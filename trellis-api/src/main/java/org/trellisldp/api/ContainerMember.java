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

import static java.util.Objects.requireNonNull;

import java.time.Instant;
import java.util.Optional;

import org.apache.jena.graph.Node;

/**
 * The metadata of a resource in a container, as it appears in a listing of that container.
 *
 * @param identifier the identifier of the member, as it is stored. A container does not have a trailing slash.
 * @param interactionModel the LDP type of the member
 * @param modified the modification date of the member
 * @param binary the binary metadata, if the member is a non-RDF resource
 */
public record ContainerMember(Node identifier, Node interactionModel, Instant modified,
        Optional<BinaryMetadata> binary) {

    /**
     * Create the metadata of a container member.
     *
     * @throws NullPointerException if any value is null
     */
    public ContainerMember {
        requireNonNull(identifier, "Identifier may not be null!");
        requireNonNull(interactionModel, "Interaction model may not be null!");
        requireNonNull(modified, "Modification date may not be null!");
        requireNonNull(binary, "Binary metadata may not be null!");
    }
}

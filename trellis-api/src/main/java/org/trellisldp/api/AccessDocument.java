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

import static java.time.temporal.ChronoUnit.MILLIS;
import static java.util.Objects.requireNonNull;

import java.time.Instant;
import java.util.UUID;

import org.apache.jena.graph.Node;

/**
 * A stored document about access to a storage.
 *
 * @param identifier the identifier of the document
 * @param storage the identifier of the root container of the storage
 * @param content the JSON document, exactly as clients receive it
 * @param created when the document was created, in milliseconds
 */
public record AccessDocument(UUID identifier, Node storage, String content, Instant created) {

    /**
     * Create a document.
     *
     * @throws NullPointerException if any value is null
     */
    public AccessDocument {
        requireNonNull(identifier, "Identifier may not be null!");
        requireNonNull(storage, "Storage may not be null!");
        requireNonNull(content, "Content may not be null!");
        created = created.truncatedTo(MILLIS);
    }
}

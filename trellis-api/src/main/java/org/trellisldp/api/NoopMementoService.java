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

import static java.util.Collections.emptySortedSet;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;

import java.time.Instant;
import java.util.SortedSet;

import org.apache.commons.rdf.api.IRI;

/**
 * A no-op MementoService implementation.
 */
@NoopImplementation
public class NoopMementoService implements MementoService {

    @Override
    public void put(final ResourceService resourceService, final IRI identifier) {
        // Intentionally left empty
    }

    @Override
    public void put(final Resource resource) {
        // Intentionally left empty
    }

    @Override
    public Resource get(final IRI identifier, final Instant time) {
        return MISSING_RESOURCE;
    }

    @Override
    public SortedSet<Instant> mementos(final IRI identifier) {
        return emptySortedSet();
    }

    @Override
    public boolean isEnabled() {
        return false;
    }
}

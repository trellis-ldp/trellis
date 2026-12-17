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
package org.trellisldp.quarkus.database;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.condition.OS.WINDOWS;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

import jakarta.inject.Inject;

import java.util.UUID;

import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.RDF;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.RDFFactory;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.LDP;

/**
 * Check that the JDBC resource service takes part in Jakarta transactions.
 */
@DisabledOnOs(value = WINDOWS, disabledReason = "Dev Services needs Linux containers")
@QuarkusTest
class TransactionTest {

    private static final RDF rdf = RDFFactory.getInstance();
    private static final IRI root = rdf.createIRI(TRELLIS_DATA_PREFIX);

    @Inject
    ResourceService resourceService;

    @Test
    void testCommittedWriteIsStored() {
        final IRI identifier = newIdentifier();
        QuarkusTransaction.begin();
        create(identifier);
        QuarkusTransaction.commit();
        assertNotEquals(MISSING_RESOURCE, resourceService.get(identifier), "Committed resource not found!");
    }

    @Test
    void testRolledBackWriteIsDiscarded() {
        final IRI identifier = newIdentifier();
        QuarkusTransaction.begin();
        create(identifier);
        QuarkusTransaction.rollback();
        assertEquals(MISSING_RESOURCE, resourceService.get(identifier), "Rolled-back resource was stored!");
    }

    private void create(final IRI identifier) {
        try (final var dataset = rdf.createDataset()) {
            resourceService.create(Metadata.builder(identifier).interactionModel(LDP.RDFSource).container(root)
                    .build(), dataset);
        } catch (final Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static IRI newIdentifier() {
        return rdf.createIRI(TRELLIS_DATA_PREFIX + "transaction-" + UUID.randomUUID());
    }
}

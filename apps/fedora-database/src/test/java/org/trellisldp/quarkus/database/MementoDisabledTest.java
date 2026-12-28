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

import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

import jakarta.inject.Inject;

import java.util.Map;
import java.util.UUID;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.LDP;

@DisabledOnOs(value = WINDOWS, disabledReason = "Dev Services needs Linux containers")
@DisabledIfSystemProperty(named = "trellis.aws.memento-bucket", matches = ".+",
        disabledReason = "Mementos in S3 cannot be turned off")
@QuarkusTest
@TestProfile(MementoDisabledTest.MementosDisabled.class)
class MementoDisabledTest {

    @Inject
    ResourceService resourceService;

    @Inject
    MementoService mementoService;

    @Test
    void testNoMementosListed() {
        final Node identifier = createURI("trellis:data/" + UUID.randomUUID());
        resourceService.create(Metadata.builder(identifier).interactionModel(LDP.RDFSource).build(),
                DatasetGraphFactory.create());
        final Resource resource = resourceService.get(identifier);
        assertEquals(identifier, resource.getIdentifier());

        mementoService.put(resource);

        assertTrue(mementoService.mementos(identifier).isEmpty(), "Mementos listed while they are disabled!");
    }

    public static class MementosDisabled implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("trellis.file.memento", "false");
        }
    }
}

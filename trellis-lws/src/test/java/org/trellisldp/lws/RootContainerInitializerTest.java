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

import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.lws.LwsAddressing.Tenancy.MULTI;
import static org.trellisldp.lws.LwsAddressing.Tenancy.SINGLE;
import static org.trellisldp.vocabulary.Trellis.PreferAccessControl;

import jakarta.enterprise.event.Startup;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.LDP;

@ExtendWith(MockitoExtension.class)
class RootContainerInitializerTest {

    private static final Node ROOT = createURI("trellis:data/storage");

    @Mock
    private ResourceService resourceService;

    @Mock
    private Resource resource;

    @Captor
    private ArgumentCaptor<Metadata> metadata;

    private final Startup event = new Startup();
    private final Set<Quad> quads = new HashSet<>();
    private RootContainerInitializer initializer;

    @BeforeEach
    void setUp() {
        initializer = new RootContainerInitializer();
        initializer.resourceService = resourceService;
        initializer.addressing = new LwsAddressing(SINGLE, "storage", Map.of());
    }

    @ParameterizedTest
    @EnumSource(Resource.SpecialResources.class)
    void testCreate(final Resource.SpecialResources state) {
        assertTrue(List.of(MISSING_RESOURCE, DELETED_RESOURCE).contains(state));
        when(resourceService.get(ROOT)).thenReturn(state);
        // The dataset is closed after this call, so copy its content
        doAnswer(inv -> {
            inv.<DatasetGraph>getArgument(1).find().forEachRemaining(quads::add);
            return null;
        }).when(resourceService).create(any(), any());

        initializer.onStartup(event);

        verify(resourceService).create(metadata.capture(), any());
        assertEquals(ROOT, metadata.getValue().getIdentifier());
        assertEquals(LDP.BasicContainer, metadata.getValue().getInteractionModel());
        assertTrue(metadata.getValue().getContainer().isEmpty());
        assertEquals(Set.of(PreferAccessControl), metadata.getValue().getMetadataGraphNames());

        // No Control mode: a client cannot manage this ACL
        final Node auth = createURI("trellis:data/storage#auth");
        assertEquals(Set.of(
                    Quad.create(PreferAccessControl, auth, ACL.mode, ACL.Read),
                    Quad.create(PreferAccessControl, auth, ACL.mode, ACL.Write),
                    Quad.create(PreferAccessControl, auth, ACL.mode, ACL.Append),
                    Quad.create(PreferAccessControl, auth, ACL.agentClass, FOAF.Agent.asNode()),
                    Quad.create(PreferAccessControl, auth, ACL.accessTo, ROOT),
                    Quad.create(PreferAccessControl, auth, ACL.default_, ROOT)), quads);
    }

    @Test
    void testExistingRoot() {
        when(resourceService.get(ROOT)).thenReturn(resource);
        initializer.onStartup(event);
        verify(resourceService, never()).create(any(), any());
    }

    @Test
    void testRootName() {
        initializer.addressing = new LwsAddressing(SINGLE, "data", Map.of());
        when(resourceService.get(any())).thenReturn(MISSING_RESOURCE);
        initializer.onStartup(event);
        verify(resourceService).create(metadata.capture(), any());
        assertEquals(createURI("trellis:data/data"), metadata.getValue().getIdentifier());
    }

    @Test
    void testMultiTenant() {
        initializer.addressing = new LwsAddressing(MULTI, "storage", Map.of());
        initializer.onStartup(event);
        verifyNoInteractions(resourceService);
    }

    @Test
    void testStorageError() {
        when(resourceService.get(ROOT)).thenThrow(new TrellisRuntimeException("Expected"));
        assertThrows(TrellisRuntimeException.class, () -> initializer.onStartup(event));
    }
}

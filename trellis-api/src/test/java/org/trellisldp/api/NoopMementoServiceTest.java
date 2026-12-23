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

import static java.time.Instant.now;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;

import java.time.Instant;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NoopMementoServiceTest {

    private static final MementoService testService = new NoopMementoService();
    private static final Node identifier = createURI("trellis:data/resource");
    private static final Instant time = now();

    @Mock
    private Resource mockResource;

    @Mock
    private ResourceService mockResourceService;

    @Mock
    private MementoService mockMementoService;

    @Test
    void testPutDefaultMethod() {
        doCallRealMethod().when(mockMementoService).put(any(ResourceService.class), any(Node.class));
        when(mockResourceService.get(any(Node.class))).thenAnswer(inv -> mockResource);

        mockMementoService.put(mockResourceService, identifier);
        verify(mockResourceService).get(identifier);
        verify(mockMementoService).put(mockResource);
    }

    @Test
    void testPutResourceServiceNoop() {
        testService.put(mockResourceService, identifier);
        verifyNoInteractions(mockResourceService);
    }

    @Test
    void testPutResourceNoop() {
        testService.put(mockResource);
        verifyNoInteractions(mockResource);
    }

    @Test
    void testGetResource() {
        assertEquals(MISSING_RESOURCE, testService.get(identifier, time));
    }

    @Test
    void testMementos() {
        assertTrue(testService.mementos(identifier).isEmpty());
        assertFalse(testService.isEnabled());
    }
}

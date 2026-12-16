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
package org.trellisldp.quarkus;

import static java.util.stream.StreamSupport.stream;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import jakarta.enterprise.inject.Instance;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.ConstraintService;

@ExtendWith(MockitoExtension.class)
class CDIConstraintServicesTest {

    @Mock
    Instance<ConstraintService> mockInstance;

    @Mock
    ConstraintService mockService1;

    @Mock
    ConstraintService mockService2;

    @Test
    void testConstraintServices() {
        when(mockInstance.iterator()).thenReturn(List.of(mockService1, mockService2).iterator());
        final CDIConstraintServices services = new CDIConstraintServices();
        services.constraintServices = mockInstance;
        assertEquals(List.of(mockService1, mockService2), stream(services.spliterator(), false).toList());
    }
}

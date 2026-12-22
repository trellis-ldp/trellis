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
package org.trellisldp.http;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.enterprise.inject.Instance;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.ConstraintService;
import org.trellisldp.api.IOService;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.NotificationService;
import org.trellisldp.api.ResourceService;

@ExtendWith(MockitoExtension.class)
class ServiceBundlerTest {

    @Mock
    private ResourceService resourceService;

    @Mock
    private IOService ioService;

    @Mock
    private BinaryService binaryService;

    @Mock
    private AuditService auditService;

    @Mock
    private MementoService mementoService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private Instance<ConstraintService> constraintServices;

    @Mock
    private ConstraintService constraint1, constraint2;

    @Mock
    private TimemapGenerator timemapGenerator;

    @Test
    void testServices() {
        when(constraintServices.iterator()).thenReturn(List.of(constraint1, constraint2).iterator());

        final ServiceBundler services = new ServiceBundler(resourceService, ioService, binaryService, auditService,
                mementoService, notificationService, constraintServices, timemapGenerator);

        assertSame(resourceService, services.getResourceService());
        assertSame(ioService, services.getIOService());
        assertSame(binaryService, services.getBinaryService());
        assertSame(auditService, services.getAuditService());
        assertSame(mementoService, services.getMementoService());
        assertSame(notificationService, services.getNotificationService());
        assertSame(timemapGenerator, services.getTimemapGenerator());
        assertIterableEquals(List.of(constraint1, constraint2), services.getConstraintServices());
    }
}

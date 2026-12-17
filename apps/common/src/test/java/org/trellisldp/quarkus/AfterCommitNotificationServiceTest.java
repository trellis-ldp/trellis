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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.Notification;
import org.trellisldp.api.NotificationService;

@ExtendWith(MockitoExtension.class)
class AfterCommitNotificationServiceTest {

    @Mock
    NotificationService mockDelegate;

    @Mock
    TransactionSynchronizationRegistry mockRegistry;

    @Mock
    Notification mockNotification;

    AfterCommitNotificationService service;

    @BeforeEach
    void setUp() {
        service = mock(AfterCommitNotificationService.class, CALLS_REAL_METHODS);
        service.delegate = mockDelegate;
        service.registry = mockRegistry;
    }

    @Test
    void testEmitOutsideTransaction() {
        when(mockRegistry.getTransactionStatus()).thenReturn(Status.STATUS_NO_TRANSACTION);
        service.emit(mockNotification);
        verify(mockDelegate).emit(mockNotification);
        verify(mockRegistry, never()).registerInterposedSynchronization(any());
    }

    @Test
    void testEmitAfterCommit() {
        final Synchronization sync = emitInTransaction();
        verify(mockDelegate, never()).emit(any());
        sync.beforeCompletion();
        sync.afterCompletion(Status.STATUS_COMMITTED);
        verify(mockDelegate).emit(mockNotification);
    }

    @Test
    void testDropOnRollback() {
        final Synchronization sync = emitInTransaction();
        sync.afterCompletion(Status.STATUS_ROLLEDBACK);
        verify(mockDelegate, never()).emit(any());
    }

    private Synchronization emitInTransaction() {
        when(mockRegistry.getTransactionStatus()).thenReturn(Status.STATUS_ACTIVE);
        service.emit(mockNotification);
        final ArgumentCaptor<Synchronization> captor = ArgumentCaptor.forClass(Synchronization.class);
        verify(mockRegistry).registerInterposedSynchronization(captor.capture());
        return captor.getValue();
    }
}

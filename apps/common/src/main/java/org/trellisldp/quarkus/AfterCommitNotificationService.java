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

import jakarta.annotation.Priority;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;

import org.trellisldp.api.Notification;
import org.trellisldp.api.NotificationService;

/**
 * Defer notifications until the surrounding transaction commits.
 *
 * <p>
 * A notification emitted inside an active transaction is held until that transaction commits, and is dropped if it
 * rolls back. Outside a transaction, a notification is emitted at once.
 */
@Decorator
@Priority(Interceptor.Priority.APPLICATION)
abstract class AfterCommitNotificationService implements NotificationService {

    @Inject
    @Delegate
    @Any
    NotificationService delegate;

    @Inject
    TransactionSynchronizationRegistry registry;

    @Override
    public void emit(final Notification notification) {
        if (registry.getTransactionStatus() == Status.STATUS_ACTIVE) {
            registry.registerInterposedSynchronization(new Synchronization() {
                @Override
                public void beforeCompletion() {
                    // Nothing to do until the outcome is known
                }

                @Override
                public void afterCompletion(final int status) {
                    if (status == Status.STATUS_COMMITTED) {
                        delegate.emit(notification);
                    }
                }
            });
        } else {
            delegate.emit(notification);
        }
    }
}

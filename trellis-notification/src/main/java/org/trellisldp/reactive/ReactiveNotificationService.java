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
package org.trellisldp.reactive;

import static org.eclipse.microprofile.reactive.messaging.Message.of;
import static org.slf4j.LoggerFactory.getLogger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.SubmissionPublisher;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Outgoing;
import org.slf4j.Logger;
import org.trellisldp.api.*;

/**
 * A MicroProfile-based notification service.
 */
@ApplicationScoped
public class ReactiveNotificationService implements NotificationService {

    private static final Logger LOGGER = getLogger(ReactiveNotificationService.class);

    public static final String REACTIVE_DESTINATION = "trellis";

    /** The number of messages to hold for a slow consumer before new messages are dropped. */
    static final int BUFFER_SIZE = 16384;

    // The default executor is the common pool, except on a single CPU, where that pool may have no threads
    private final SubmissionPublisher<Message<String>> publisher =
        new SubmissionPublisher<>(new CompletableFuture<Void>().defaultExecutor(), BUFFER_SIZE);

    @Inject
    NotificationSerializationService serializer;

    @Inject
    Event<Notification> trellisNotification;

    @Override
    public void emit(final Notification notification) {
        LOGGER.debug("Sending message to reactive destination: {}", notification.getIdentifier());
        trellisNotification.fireAsync(notification);
        // Never block the caller: if the consumer has fallen too far behind, drop the message instead
        publisher.offer(of(serializer.serialize(notification)), (subscriber, message) -> {
            LOGGER.warn("Notification buffer is full, dropping message: {}", notification.getIdentifier());
            return false;
        });
    }

    /**
     * Send the notification to the reactive stream destination.
     *
     * @return the stream of messages
     */
    @Outgoing(REACTIVE_DESTINATION)
    public Flow.Publisher<Message<String>> publish() {
        return publisher;
    }
}

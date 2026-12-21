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

import static java.time.Duration.ofSeconds;
import static java.time.Instant.now;
import static java.util.Collections.singleton;
import static java.util.Optional.of;
import static java.util.concurrent.Executors.newFixedThreadPool;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;

import io.smallrye.config.inject.ConfigExtension;
import io.smallrye.reactive.messaging.providers.MediatorFactory;
import io.smallrye.reactive.messaging.providers.connectors.WorkerPoolRegistry;
import io.smallrye.reactive.messaging.providers.extension.HealthCenter;
import io.smallrye.reactive.messaging.providers.extension.MediatorManager;
import io.smallrye.reactive.messaging.providers.extension.ReactiveMessagingExtension;
import io.smallrye.reactive.messaging.providers.impl.InternalChannelRegistry;
import io.smallrye.reactive.messaging.providers.wiring.Wiring;

import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Flow;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;

import org.apache.commons.rdf.api.RDF;
import org.apache.commons.rdf.simple.SimpleRDF;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.weld.junit.jupiter.WeldInitiator;
import org.jboss.weld.junit.jupiter.WeldJunit5Extension;
import org.jboss.weld.junit.jupiter.WeldSetup;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.*;
import org.trellisldp.notification.jackson.DefaultNotificationSerializationService;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

@ExtendWith(WeldJunit5Extension.class)
@ExtendWith(MockitoExtension.class)
class ReactiveNotificationServiceTest {

    private static final RDF rdf = new SimpleRDF();
    private final Instant time = now();

    @BeforeAll
    static void initConfig() {
        // The reactive messaging extension reads the configuration while the container is validated, which may
        // happen before ConfigExtension creates it, so create it before the container starts.
        ConfigProvider.getConfig();
    }

    @WeldSetup
    private WeldInitiator weld = WeldInitiator.of(WeldInitiator.createWeld()
                                       .beanClasses(
                                           MediatorFactory.class,
                                           MediatorManager.class,
                                           HealthCenter.class,
                                           InternalChannelRegistry.class,
                                           TestCollector.class,
                                           NotificationCollector.class,
                                           ReactiveNotificationService.class,
                                           WorkerPoolRegistry.class,
                                           Wiring.class,
                                           DefaultNotificationSerializationService.class)
                                       .extensions(new ConfigExtension(), new ReactiveMessagingExtension()));

    @Inject
    private TestCollector collector;

    @Inject
    private NotificationCollector notifications;

    @Inject
    private ReactiveNotificationService service;

    @Mock
    private Notification mockNotification;

    @BeforeEach
    void setUp() {
        notifications.clear();
        collector.clear();
    }

    @Test
    void testReactiveStream() {
        when(mockNotification.getObject()).thenReturn(of(rdf.createIRI(TRELLIS_DATA_PREFIX + "resource")));
        when(mockNotification.getAgents()).thenReturn(singleton(Trellis.AdministratorAgent));
        when(mockNotification.getIdentifier()).thenReturn(rdf.createIRI("urn:test"));
        when(mockNotification.getCreated()).thenReturn(time);
        when(mockNotification.getTypes()).thenReturn(singleton(AS.Update));
        when(mockNotification.getObjectTypes()).thenReturn(singleton(LDP.RDFSource));

        service.emit(mockNotification);
        await().atMost(5, SECONDS).until(() -> collector.getResults().size() == 1);
        assertEquals(1, collector.getResults().size(), "Incorrect number of messages!");
        service.emit(mockNotification);
        await().atMost(5, SECONDS).until(() -> collector.getResults().size() == 2);
        assertEquals(2, collector.getResults().size(), "Incorrect number of messages!");
        service.emit(mockNotification);
        service.emit(mockNotification);
        await().atMost(5, SECONDS).until(() -> collector.getResults().size() == 4);
        assertEquals(4, collector.getResults().size(), "Incorrect number of messages!");
    }

    @Test
    void testCdiNotification() {
        when(mockNotification.getObject()).thenReturn(of(rdf.createIRI(TRELLIS_DATA_PREFIX + "resource")));
        when(mockNotification.getAgents()).thenReturn(singleton(Trellis.AdministratorAgent));
        when(mockNotification.getIdentifier()).thenReturn(rdf.createIRI("urn:test"));
        when(mockNotification.getCreated()).thenReturn(time);
        when(mockNotification.getTypes()).thenReturn(singleton(AS.Update));
        when(mockNotification.getObjectTypes()).thenReturn(singleton(LDP.RDFSource));

        service.emit(mockNotification);
        await().atMost(5, SECONDS).until(() -> notifications.getResults().size() > 0);
    }

    @Test
    void testConcurrentEmit() throws InterruptedException, ExecutionException, TimeoutException {
        final int threads = 8;
        final int messages = 500;
        final ReactiveNotificationService svc = buildService();
        final Set<String> received = ConcurrentHashMap.newKeySet();
        svc.publish().subscribe(new TestSubscriber(Long.MAX_VALUE, received));

        final CountDownLatch start = new CountDownLatch(1);
        final List<Future<?>> futures = new ArrayList<>();
        try (final ExecutorService executor = newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                final int thread = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    for (int j = 0; j < messages; j++) {
                        svc.emit(buildNotification("urn:test:" + thread + ":" + j));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (final Future<?> future : futures) {
                future.get(30, SECONDS);
            }
        }
        await().atMost(15, SECONDS).until(() -> received.size() == threads * messages);
    }

    @Test
    void testSlowConsumerDoesNotBlock() {
        final int extra = 10;
        final ReactiveNotificationService svc = buildService();
        final Set<String> received = ConcurrentHashMap.newKeySet();
        final TestSubscriber subscriber = new TestSubscriber(0, received);
        svc.publish().subscribe(subscriber);

        assertTimeoutPreemptively(ofSeconds(30), () -> {
            for (int i = 0; i < ReactiveNotificationService.BUFFER_SIZE + extra; i++) {
                svc.emit(buildNotification("urn:test:" + i));
            }
        });

        await().atMost(5, SECONDS).until(() -> subscriber.subscription != null);
        subscriber.subscription.request(Long.MAX_VALUE);
        await().atMost(15, SECONDS).until(() -> received.size() == ReactiveNotificationService.BUFFER_SIZE);
        assertFalse(received.contains("urn:test:" + ReactiveNotificationService.BUFFER_SIZE), "Message not dropped!");
    }

    @SuppressWarnings("unchecked")
    private static ReactiveNotificationService buildService() {
        final ReactiveNotificationService svc = new ReactiveNotificationService();
        svc.serializer = notification -> notification.getIdentifier().getIRIString();
        svc.trellisNotification = mock(Event.class, withSettings().stubOnly());
        return svc;
    }

    private static Notification buildNotification(final String identifier) {
        final Notification notification = mock(Notification.class, withSettings().stubOnly());
        when(notification.getIdentifier()).thenReturn(rdf.createIRI(identifier));
        return notification;
    }

    private static class TestSubscriber implements Flow.Subscriber<Message<String>> {
        private final long initialRequest;
        private final Set<String> received;
        private volatile Flow.Subscription subscription;

        TestSubscriber(final long initialRequest, final Set<String> received) {
            this.initialRequest = initialRequest;
            this.received = received;
        }

        @Override
        public void onSubscribe(final Flow.Subscription subscription) {
            this.subscription = subscription;
            if (initialRequest > 0) {
                subscription.request(initialRequest);
            }
        }

        @Override
        public void onNext(final Message<String> message) {
            received.add(message.getPayload());
        }

        @Override
        public void onError(final Throwable error) {
            // not used
        }

        @Override
        public void onComplete() {
            // not used
        }
    }
}

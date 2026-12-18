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
package org.trellisldp.aws;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.Notification;
import org.trellisldp.api.NotificationSerializationService;

import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.SnsException;

@ExtendWith(MockitoExtension.class)
class SNSNotificationServiceTest {

    private static final String TOPIC = "arn:aws:sns:us-east-1:000000000000:trellis";

    @Mock
    private SnsClient sns;

    @Mock
    private NotificationSerializationService serializer;

    @Mock
    private Notification notification;

    private SNSNotificationService service;

    @BeforeEach
    void setUp() {
        service = new SNSNotificationService();
        service.sns = sns;
        service.serializer = serializer;
        service.topic = TOPIC;
        service.init();
    }

    @Test
    void testEmit() {
        when(serializer.serialize(notification)).thenReturn("{\"type\":\"Update\"}");
        service.emit(notification);

        final ArgumentCaptor<PublishRequest> request = ArgumentCaptor.forClass(PublishRequest.class);
        verify(sns).publish(request.capture());
        assertEquals(TOPIC, request.getValue().topicArn());
        assertEquals("{\"type\":\"Update\"}", request.getValue().message());
    }

    @Test
    void testEmitError() {
        when(serializer.serialize(notification)).thenReturn("{\"type\":\"Update\"}");
        when(sns.publish(any(PublishRequest.class))).thenThrow(SnsException.builder().message("expected").build());
        assertDoesNotThrow(() -> service.emit(notification));
    }

    @Test
    void testNullNotification() {
        assertThrows(NullPointerException.class, () -> service.emit(null));
    }
}

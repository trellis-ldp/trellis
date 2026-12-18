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

import static java.util.Objects.requireNonNull;
import static org.slf4j.LoggerFactory.getLogger;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.Notification;
import org.trellisldp.api.NotificationSerializationService;
import org.trellisldp.api.NotificationService;

import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;

/**
 * A {@link NotificationService} that publishes notifications to an SNS topic.
 */
@ApplicationScoped
@Alternative
@Priority(10)
public class SNSNotificationService implements NotificationService {

    /** The configuration key for the ARN of the SNS topic. */
    public static final String CONFIG_AWS_TOPIC = "trellis.aws.topic";

    private static final Logger LOGGER = getLogger(SNSNotificationService.class);

    private final SnsClient sns;
    private final NotificationSerializationService serializer;
    private final String topic;

    /**
     * Create an SNS-based notification service.
     *
     * @param sns the SNS client
     * @param serializer the notification serializer
     * @param topic the ARN of the SNS topic
     */
    @Inject
    public SNSNotificationService(final SnsClient sns, final NotificationSerializationService serializer,
            @ConfigProperty(name = CONFIG_AWS_TOPIC) final String topic) {
        this.sns = requireNonNull(sns, "SNS client may not be null!");
        this.serializer = requireNonNull(serializer, "Serializer may not be null!");
        this.topic = requireNonNull(topic, "Topic may not be null!");
        LOGGER.info("Publishing notifications to the SNS topic {}", topic);
    }

    @Override
    public void emit(final Notification notification) {
        requireNonNull(notification, "Cannot emit a null notification!");
        try {
            sns.publish(PublishRequest.builder().topicArn(topic).message(serializer.serialize(notification))
                    .build());
        } catch (final RuntimeException ex) {
            LOGGER.error("Error publishing to SNS topic {}: {}", topic, ex.getMessage());
        }
    }
}

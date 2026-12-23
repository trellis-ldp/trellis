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
package org.trellisldp.notification.jackson;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_ABSENT;
import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;
import java.util.Map;

import org.apache.jena.graph.Node;
import org.trellisldp.api.Notification;
import org.trellisldp.vocabulary.AS;

/**
 * A structure used for serializing an Notification into an ActivityStream 2.0 JSON object.
 *
 * @see <a href="https://www.w3.org/TR/activitystreams-core/">Activity Streams 2.0</a>
 *
 * @param context the JSON-LD context
 * @param id the notification identifier
 * @param type the notification types
 * @param actor the actors associated with this notification
 * @param object the resource that is the object of this notification
 * @param published the created date
 *
 * @author acoburn
 */
@JsonInclude(NON_ABSENT)
@JsonPropertyOrder({"@context", "id", "type", "actor", "object", "published"})
record ActivityStreamMessage(@JsonProperty("@context") List<Object> context, String id, List<String> type,
        @JsonInclude(NON_EMPTY) List<String> actor, NotificationResource object, String published) {

    private static final List<Object> CONTEXT = List.of("https://www.w3.org/ns/activitystreams",
            Map.of("state", Map.of("@id", "http://www.w3.org/2011/http-headers#etag")));

    /**
     * The resource that is the object of a message.
     *
     * @param id the identifier
     * @param type the resource types
     * @param state the resource state
     */
    @JsonInclude(NON_ABSENT)
    record NotificationResource(String id, @JsonInclude(NON_EMPTY) List<String> type, String state) { }

    /**
     * Create an ActivityStreamMessage from a notification.
     *
     * @param notification The notification
     * @return an ActivityStreamMessage
     */
    static ActivityStreamMessage from(final Notification notification) {
        final List<String> types = notification.getTypes().stream().map(Node::getURI)
            .map(type -> type.startsWith(AS.getNamespace()) ? type.substring(AS.getNamespace().length()) : type)
            .toList();
        final List<String> actors = notification.getAgents().stream().map(Node::getURI).toList();
        final NotificationResource object = notification.getObject().map(Node::getURI)
            .map(uri -> new NotificationResource(uri,
                        notification.getObjectTypes().stream().map(Node::getURI).toList(),
                        notification.getObjectState().orElse(null)))
            .orElse(null);

        return new ActivityStreamMessage(CONTEXT, notification.getIdentifier().getURI(), types, actors, object,
                notification.getCreated().toString());
    }
}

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

import static java.util.Optional.of;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.apache.commons.rdf.api.RDF;
import org.junit.jupiter.api.Test;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.PROV;

class NoopNotificationSerializationServiceTest {

    private static final RDF rdf = RDFFactory.getInstance();
    private static final String IDENTIFIER = "urn:uuid:e5297053-52fd-4bed-a840-7ef2ba94f7de";

    @Test
    void testNoopNotificationSerializationService() {
        final Notification notification = mock(Notification.class);
        when(notification.getTypes()).thenReturn(List.of());
        when(notification.getIdentifier()).thenReturn(rdf.createIRI(IDENTIFIER));
        final NotificationSerializationService svc = new NoopNotificationSerializationService();
        assertEquals("""
                {
                  "@context": "https://www.w3.org/ns/activitystreams",
                  "id": "%s"
                }""".formatted(IDENTIFIER), svc.serialize(notification));
    }

    @Test
    void testNoopNotificationSerializationWithNotificationIRIAndType() {
        final String object = "http://example.com/resource";
        final Notification notification = mock(Notification.class);
        when(notification.getObject()).thenReturn(of(rdf.createIRI(object)));
        when(notification.getTypes()).thenReturn(List.of(AS.Update));
        when(notification.getIdentifier()).thenReturn(rdf.createIRI(IDENTIFIER));
        final NotificationSerializationService svc = new NoopNotificationSerializationService();
        assertEquals("""
                {
                  "@context": "https://www.w3.org/ns/activitystreams",
                  "id": "%s",
                  "type": "Update",
                  "object": "%s"
                }""".formatted(IDENTIFIER, object), svc.serialize(notification));
    }

    @Test
    void testNoopNotificationSerializationWithNotificationIRIAndMultipleTypes() {
        final String object = "http://example.com/resource";
        final Notification notification = mock(Notification.class);
        when(notification.getObject()).thenReturn(of(rdf.createIRI(object)));
        when(notification.getTypes()).thenReturn(List.of(AS.Update, PROV.Activity));
        when(notification.getIdentifier()).thenReturn(rdf.createIRI(IDENTIFIER));
        final NotificationSerializationService svc = new NoopNotificationSerializationService();
        assertEquals("""
                {
                  "@context": "https://www.w3.org/ns/activitystreams",
                  "id": "%s",
                  "type": ["Update","http://www.w3.org/ns/prov#Activity"],
                  "object": "%s"
                }""".formatted(IDENTIFIER, object), svc.serialize(notification));
    }
}


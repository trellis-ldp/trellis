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
module org.trellisldp.notification {
    exports org.trellisldp.notification.jackson;
    exports org.trellisldp.reactive;

    requires org.trellisldp.api;
    requires org.trellisldp.vocabulary;
    requires com.fasterxml.jackson.annotation;
    requires tools.jackson.core;
    requires tools.jackson.databind;
    requires jakarta.cdi;
    requires jakarta.inject;
    requires smallrye.reactive.messaging.api;
    requires org.slf4j;
    requires org.apache.commons.rdf.api;

    opens org.trellisldp.notification.jackson to tools.jackson.databind;

    provides org.trellisldp.api.NotificationSerializationService
        with org.trellisldp.notification.jackson.DefaultNotificationSerializationService;
}

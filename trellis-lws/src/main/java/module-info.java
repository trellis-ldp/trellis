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
module org.trellisldp.lws {
    exports org.trellisldp.lws;

    requires transitive org.trellisldp.http;

    requires org.trellisldp.api;

    requires org.apache.jena.arq;
    requires org.apache.jena.base;
    requires org.apache.jena.core;
    requires org.slf4j;

    requires com.fasterxml.jackson.annotation;
    requires jakarta.annotation;
    requires jakarta.cdi;
    requires jakarta.inject;
    requires jakarta.json;
    requires jakarta.transaction;
    requires jakarta.ws.rs;
    requires microprofile.jwt.auth.api;
    requires org.eclipse.microprofile.config;
    requires tools.jackson.databind;
    requires static micrometer.core;
    requires static org.eclipse.microprofile.openapi;

    opens org.trellisldp.lws;
}

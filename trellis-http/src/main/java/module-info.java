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
module org.trellisldp.http {
    exports org.trellisldp.audit;
    exports org.trellisldp.common;
    exports org.trellisldp.constraint;
    exports org.trellisldp.http;

    requires org.trellisldp.api;

    requires org.apache.commons.rdf.api;
    requires org.slf4j;

    requires jakarta.cdi;
    requires jakarta.inject;
    requires jakarta.annotation;
    requires jakarta.transaction;
    requires jakarta.ws.rs;
    requires jakarta.xml.bind;
    requires org.eclipse.microprofile.config;
    requires static micrometer.core;
    requires static org.eclipse.microprofile.openapi;

    opens org.trellisldp.audit;
    opens org.trellisldp.common;
    opens org.trellisldp.constraint;
    opens org.trellisldp.http;

    provides org.trellisldp.api.AuditService
        with org.trellisldp.audit.DefaultAuditService;
    provides org.trellisldp.api.ConstraintService
        with org.trellisldp.constraint.LdpConstraintService;
}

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
module org.trellisldp.aws {
    exports org.trellisldp.aws;

    requires transitive org.trellisldp.api;
    requires transitive org.trellisldp.vocabulary;

    requires org.apache.commons.rdf.api;
    requires org.apache.jena.arq;
    requires org.apache.jena.commonsrdf;
    requires org.apache.jena.core;
    requires org.slf4j;
    requires jakarta.annotation;
    requires jakarta.cdi;
    requires jakarta.inject;
    requires org.eclipse.microprofile.config;
    requires software.amazon.awssdk.awscore;
    requires software.amazon.awssdk.core;
    requires software.amazon.awssdk.services.s3;
    requires software.amazon.awssdk.services.sns;

    opens org.trellisldp.aws;
}

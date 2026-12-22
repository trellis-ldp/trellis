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
package org.trellisldp.http;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import org.trellisldp.api.AuditService;
import org.trellisldp.api.BinaryService;
import org.trellisldp.api.ConstraintService;
import org.trellisldp.api.IOService;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.NotificationService;
import org.trellisldp.api.ResourceService;

/**
 * The services that the HTTP request handlers use.
 */
@ApplicationScoped
public class ServiceBundler {

    private final ResourceService resourceService;
    private final IOService ioService;
    private final BinaryService binaryService;
    private final AuditService auditService;
    private final MementoService mementoService;
    private final NotificationService notificationService;
    private final Instance<ConstraintService> constraintServices;
    private final TimemapGenerator timemapGenerator;

    /**
     * Create a service bundler.
     *
     * @param resourceService a service for interacting with resources
     * @param ioService a service for handling RDF serialization and parsing
     * @param binaryService a service for handling binary content
     * @param auditService the service for handling audit events
     * @param mementoService the service for interacting with memento resources
     * @param notificationService the service for emitting notifications
     * @param constraintServices the constraint services
     * @param timemapGenerator the service for generating TimeMaps
     */
    @Inject
    public ServiceBundler(final ResourceService resourceService,
            final IOService ioService,
            final BinaryService binaryService,
            final AuditService auditService,
            final MementoService mementoService,
            final NotificationService notificationService,
            final Instance<ConstraintService> constraintServices,
            final TimemapGenerator timemapGenerator) {
        this.resourceService = resourceService;
        this.ioService = ioService;
        this.binaryService = binaryService;
        this.auditService = auditService;
        this.mementoService = mementoService;
        this.notificationService = notificationService;
        this.constraintServices = constraintServices;
        this.timemapGenerator = timemapGenerator;
    }

    /**
     * Create a service bundler without any services, for CDI client proxies.
     */
    protected ServiceBundler() {
        this(null, null, null, null, null, null, null, null);
    }

    /**
     * Get the {@link ResourceService} for the application.
     * @return a service for interacting with resources
     */
    public ResourceService getResourceService() {
        return resourceService;
    }

    /**
     * Get the {@link IOService} for the application.
     * @return a service for handling RDF serialization and parsing
     */
    public IOService getIOService() {
        return ioService;
    }

    /**
     * Get the {@link BinaryService} for the application.
     * @return a service for handling binary content
     */
    public BinaryService getBinaryService() {
        return binaryService;
    }

    /**
     * Get the {@link AuditService} for the application.
     * @return the service for handling audit events
     */
    public AuditService getAuditService() {
        return auditService;
    }

    /**
     * Get the {@link MementoService} for the application.
     * @return the service for interacting with memento resources
     */
    public MementoService getMementoService() {
        return mementoService;
    }

    /**
     * Get the {@link NotificationService} for the application.
     * @return the service for emitting notifications
     */
    public NotificationService getNotificationService() {
        return notificationService;
    }

    /**
     * Get all of the {@link ConstraintService} beans in the application.
     * @return the constraint services
     */
    public Iterable<ConstraintService> getConstraintServices() {
        return constraintServices;
    }

    /**
     * Get the {@link TimemapGenerator} for the application.
     * @return the service for generating TimeMaps
     */
    public TimemapGenerator getTimemapGenerator() {
        return timemapGenerator;
    }
}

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
package org.trellisldp.webac;

import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.webac.WebAcFilter.CONFIG_WEBAC_ENABED;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.apache.jena.graph.Node;
import org.trellisldp.api.AuthorizationService;
import org.trellisldp.api.Session;
import org.trellisldp.vocabulary.ACL;

/**
 * Applies the rules of the {@link WebAcFilter} outside a request.
 */
@ApplicationScoped
public class WebAcAuthorizationService implements AuthorizationService {

    @Inject
    WebAcService accessService;

    private final boolean enabled;

    /**
     * Create the service from the configuration.
     */
    public WebAcAuthorizationService() {
        this.enabled = getConfig().getOptionalValue(CONFIG_WEBAC_ENABED, Boolean.class).orElse(Boolean.TRUE);
    }

    @Override
    public boolean canDelete(final Node identifier, final Session session) {
        return !enabled || accessService.getAccessModes(identifier, session).contains(ACL.Write);
    }
}

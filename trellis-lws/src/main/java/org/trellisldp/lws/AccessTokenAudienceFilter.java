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
package org.trellisldp.lws;

import static jakarta.ws.rs.Priorities.AUTHENTICATION;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Startup;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.ext.Provider;

import java.security.Principal;
import java.util.Set;

import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.slf4j.Logger;

/**
 * Rejects an access token that is not for the storage of the requested resource.
 *
 * <p>The application has already checked everything else in the token. This check is separate because the audience
 * depends on the URL of the request.
 *
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-oauth/">LWS OAuth profile</a>
 */
@Provider
@ApplicationScoped
@Priority(AccessTokenAudienceFilter.PRIORITY)
public class AccessTokenAudienceFilter implements ContainerRequestFilter {

    /** After the filter that sets the security context, and before the access control. */
    static final int PRIORITY = AUTHENTICATION + 20;

    private static final Logger LOGGER = getLogger(AccessTokenAudienceFilter.class);

    @Inject
    LwsAddressing addressing;

    private final String baseUrl;

    /**
     * Create the filter from the configuration.
     */
    public AccessTokenAudienceFilter() {
        this(getConfig());
    }

    AccessTokenAudienceFilter(final Config config) {
        this.baseUrl = config.getOptionalValue(CONFIG_HTTP_BASE_URL, String.class).orElse(null);
    }

    /**
     * Warn if the audience depends on headers that a client controls.
     *
     * @param event the startup event
     */
    void onStartup(@Observes final Startup event) {
        if (baseUrl == null) {
            LOGGER.warn("Set {} in production: without it, a client can choose the expected audience of its token "
                    + "with the Host and Forwarded headers", CONFIG_HTTP_BASE_URL);
        }
    }

    @Override
    public void filter(final ContainerRequestContext ctx) {
        final Principal principal = ctx.getSecurityContext().getUserPrincipal();
        if (principal == null || principal instanceof JsonWebToken jwt && jwt.getRawToken() == null) {
            return; // The request has no token
        }
        AuthenticationChallengeFilter.getRealm(addressing, baseUrl, ctx).ifPresent(realm -> {
            if (!hasAudience(principal, realm)) {
                LOGGER.debug("The audience of the access token does not include {}", realm);
                // Another filter sets the complete challenge
                throw new NotAuthorizedException("Bearer");
            }
        });
    }

    private static boolean hasAudience(final Principal principal, final String realm) {
        if (principal instanceof JsonWebToken jwt) {
            final Set<String> audience = jwt.getAudience();
            return audience != null && audience.contains(realm);
        }
        return false;
    }
}

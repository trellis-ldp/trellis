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

import static jakarta.ws.rs.core.HttpHeaders.AUTHORIZATION;
import static jakarta.ws.rs.core.HttpHeaders.WWW_AUTHENTICATE;
import static jakarta.ws.rs.core.Response.Status.UNAUTHORIZED;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

import java.util.Optional;

import org.eclipse.microprofile.config.Config;

/**
 * Tells a client how to get an access token, if it needs one for its request.
 *
 * <p>This replaces the challenges of every {@code 401} response: the ones of the access control, which do not know the
 * storage of a resource, and the ones of the application, for a token that is not valid.
 *
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-oauth/">LWS OAuth profile</a>
 */
@Provider
@ApplicationScoped
public class AuthenticationChallengeFilter implements ContainerResponseFilter {

    private static final String BEARER = "Bearer";

    @Inject
    LwsAddressing addressing;

    private final String baseUrl;

    /**
     * Create the filter from the configuration.
     */
    public AuthenticationChallengeFilter() {
        this(getConfig());
    }

    AuthenticationChallengeFilter(final Config config) {
        this.baseUrl = config.getOptionalValue(CONFIG_HTTP_BASE_URL, String.class).orElse(null);
    }

    @Override
    public void filter(final ContainerRequestContext req, final ContainerResponseContext res) {
        if (res.getStatus() == UNAUTHORIZED.getStatusCode()) {
            res.getHeaders().putSingle(WWW_AUTHENTICATE, getChallenge(req));
        }
    }

    private String getChallenge(final ContainerRequestContext req) {
        final String path = getPath(req);
        final String base = ProtectedResourceMetadataEndpoint.getBaseUrl(baseUrl, req.getUriInfo(), req.getHeaders());

        final StringBuilder challenge = new StringBuilder(BEARER);
        // A URL that is not in a storage has no realm
        getRealm(addressing, baseUrl, req).ifPresent(realm -> {
            addParameter(challenge, "realm", realm);
            addParameter(challenge, "resource_metadata",
                    ProtectedResourceMetadataEndpoint.getMetadataUrl(base, path,
                        req.getUriInfo().getRequestUri().getRawQuery()));
        });
        // With a valid token, a client that has no access gets a 403 response
        if (hasToken(req.getHeaderString(AUTHORIZATION))) {
            addParameter(challenge, "error", "invalid_token");
        }
        return challenge.toString();
    }

    /**
     * Get the realm of a request, which is the URL of the storage.
     *
     * @param addressing the addressing of the server
     * @param configured the base URL from the configuration, or null if there is none
     * @param req the request
     * @return the realm, or nothing if the URL of the request is not in a storage
     */
    static Optional<String> getRealm(final LwsAddressing addressing, final String configured,
            final ContainerRequestContext req) {
        return addressing.getStorage(getPath(req)).map(storage ->
                ProtectedResourceMetadataEndpoint.getBaseUrl(configured, req.getUriInfo(), req.getHeaders()) + storage);
    }

    private static String getPath(final ContainerRequestContext req) {
        final String serverPath = req.getUriInfo().getBaseUri().getRawPath();
        final String path = req.getUriInfo().getRequestUri().getRawPath();
        return path.startsWith(serverPath) ? path.substring(serverPath.length()) : path;
    }

    private static boolean hasToken(final String authorization) {
        // The name of an authentication scheme is not case-sensitive
        return authorization != null && authorization.regionMatches(true, 0, BEARER + " ", 0, BEARER.length() + 1);
    }

    /**
     * Add a parameter with a value that does not need escaping: a URL cannot have quotes or backslashes.
     */
    private static void addParameter(final StringBuilder challenge, final String name, final String value) {
        challenge.append(challenge.length() == BEARER.length() ? " " : ", ")
            .append(name).append("=\"").append(value).append('"');
    }
}

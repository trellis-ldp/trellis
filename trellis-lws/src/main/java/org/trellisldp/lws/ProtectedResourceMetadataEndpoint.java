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

import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;

import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Startup;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.util.List;
import java.util.Optional;

import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.trellisldp.http.TrellisRequest;

/**
 * Serves the OAuth metadata of every URL in a storage.
 *
 * <p>The metadata depends only on the URL and the configuration. It does not tell a client whether the resource or the
 * storage exists, so everyone can read it.
 *
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-oauth/#protected-resource-metadata">Protected Resource
 *     Metadata</a>
 */
@ApplicationScoped
@Path(ProtectedResourceMetadataEndpoint.PATH + "{path: .*}")
@PermitAll
public class ProtectedResourceMetadataEndpoint {

    /**
     * The configuration key for the issuer identifier of the authorization server. Quarkus OIDC uses the same setting
     * to check the issuer of a token. Without a value, there is no metadata.
     */
    public static final String CONFIG_OIDC_TOKEN_ISSUER = "quarkus.oidc.token.issuer";

    static final String PATH = ".well-known/oauth-protected-resource";

    private static final String SLASH = "/";

    @Inject
    LwsAddressing addressing;

    @Context
    UriInfo uriInfo;

    @Context
    HttpHeaders headers;

    private final String issuer;
    private final String baseUrl;

    /**
     * Create the endpoint from the configuration.
     *
     * @throws IllegalArgumentException if the issuer is not a valid issuer identifier
     */
    public ProtectedResourceMetadataEndpoint() {
        this(getConfig());
    }

    ProtectedResourceMetadataEndpoint(final Config config) {
        this.issuer = config.getOptionalValue(CONFIG_OIDC_TOKEN_ISSUER, String.class).orElse(null);
        if (issuer != null) {
            checkIssuer(issuer);
        }
        this.baseUrl = config.getOptionalValue(CONFIG_HTTP_BASE_URL, String.class).orElse(null);
    }

    /**
     * Create this bean at startup, so that an invalid setting stops the application.
     *
     * @param event the startup event
     */
    void onStartup(@Observes final Startup event) {
        // The constructor checks the configuration
    }

    /**
     * Get the metadata of a resource.
     *
     * @return the response
     */
    @GET
    @Operation(summary = "Get the OAuth metadata of a resource")
    @APIResponse(
        responseCode = "200",
        description = "The authorization server that issues access tokens for the resource")
    @APIResponse(
        responseCode = "404",
        description = "The URL is not in a storage, or the server has no authorization server")
    public Response getMetadata() {
        if (issuer == null) {
            throw new NotFoundException();
        }
        final String resource = getResource().orElseThrow(NotFoundException::new);
        return Response.ok(Json.write(new ProtectedResourceMetadata(resource, List.of(issuer))), APPLICATION_JSON)
            .build();
    }

    /**
     * Get the URL of the resource, if it is in a storage.
     *
     * <p>A client compares this with the URL that it requested, so this keeps the encoding and the query. The
     * well-known path is directly after the host, so the rest of the path includes the path of the base URL.
     */
    private Optional<String> getResource() {
        final String prefix = uriInfo.getBaseUri().getRawPath() + PATH;
        final URI uri = uriInfo.getRequestUri();
        if (!uri.getRawPath().startsWith(prefix)) {
            return Optional.empty();
        }
        // The URL of the metadata does not have the slash of a URL that has no other path
        final String suffix = uri.getRawPath().substring(prefix.length());
        final String path = suffix.isEmpty() ? SLASH : suffix;
        final URI base = URI.create(getBaseUrl(baseUrl, uriInfo, headers.getRequestHeaders()));
        if (!path.startsWith(base.getRawPath())
                || addressing.getStorage(path.substring(base.getRawPath().length())).isEmpty()) {
            return Optional.empty();
        }
        final String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
        return Optional.of(base.getScheme() + "://" + base.getRawAuthority() + path + query);
    }

    /**
     * Get the URL of the metadata of a resource.
     *
     * @param baseUrl the base URL of the server, with a trailing slash
     * @param path the path of the resource, relative to the base URL and still percent-encoded
     * @param query the query of the resource, still percent-encoded, or null if there is none
     * @return the URL of the metadata, which is on the same host as the resource
     */
    static String getMetadataUrl(final String baseUrl, final String path, final String query) {
        final URI base = URI.create(baseUrl);
        final String resource = base.getRawPath() + path;
        return base.getScheme() + "://" + base.getRawAuthority() + SLASH + PATH
            + (SLASH.equals(resource) ? "" : resource) + (query == null ? "" : "?" + query);
    }

    /**
     * Get the base URL of the server.
     *
     * @param configured the base URL from the configuration, or null if there is none
     * @param uriInfo the URI information of the request
     * @param headers the headers of the request
     * @return the base URL, with a trailing slash
     */
    static String getBaseUrl(final String configured, final UriInfo uriInfo,
            final MultivaluedMap<String, String> headers) {
        final String base = configured != null ? configured
            : TrellisRequest.buildBaseUrl(uriInfo.getBaseUri(), headers);
        return base.endsWith(SLASH) ? base : base + SLASH;
    }

    private static void checkIssuer(final String issuer) {
        final URI uri;
        try {
            uri = URI.create(issuer);
        } catch (final IllegalArgumentException ex) {
            throw new IllegalArgumentException(invalid(issuer), ex);
        }
        // Plain HTTP is only for development, but the server cannot tell
        if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException(invalid(issuer));
        }
    }

    private static String invalid(final String issuer) {
        return "Invalid value in " + CONFIG_OIDC_TOKEN_ISSUER + ": " + issuer;
    }
}

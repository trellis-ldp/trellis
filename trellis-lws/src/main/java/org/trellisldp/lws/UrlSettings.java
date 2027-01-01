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

import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_BASE_URL;

import java.net.URI;

import org.eclipse.microprofile.config.Config;

/**
 * Reads the settings that are URLs.
 */
final class UrlSettings {

    private static final String SLASH = "/";

    /**
     * Get the base URL of the server.
     *
     * <p>This is required. The headers of a request also have a URL, but a client controls them, and the audience of an
     * access token depends on this URL.
     *
     * @param config the configuration
     * @return the base URL, with a trailing slash
     * @throws IllegalArgumentException if there is no base URL or if it is not valid
     */
    static String getBaseUrl(final Config config) {
        final String url = config.getOptionalValue(CONFIG_HTTP_BASE_URL, String.class).orElseThrow(() ->
                new IllegalArgumentException("Set " + CONFIG_HTTP_BASE_URL + " to the public URL of this server"));
        check(CONFIG_HTTP_BASE_URL, url);
        return url.endsWith(SLASH) ? url : url + SLASH;
    }

    /**
     * Check that a setting is an HTTP URL without a query or a fragment.
     *
     * @param key the configuration key
     * @param url the value
     * @throws IllegalArgumentException if the value is not valid
     */
    static void check(final String key, final String url) {
        final URI uri;
        try {
            uri = URI.create(url);
        } catch (final IllegalArgumentException ex) {
            throw new IllegalArgumentException(invalid(key, url), ex);
        }
        // Plain HTTP is only for development, but the server cannot tell
        if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException(invalid(key, url));
        }
    }

    private static String invalid(final String key, final String url) {
        return "Invalid value in " + key + ": " + url;
    }

    private UrlSettings() {
        // prevent instantiation
    }
}

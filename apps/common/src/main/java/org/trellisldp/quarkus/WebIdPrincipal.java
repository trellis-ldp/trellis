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
package org.trellisldp.quarkus;

import static org.slf4j.LoggerFactory.getLogger;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.slf4j.Logger;

/** A WebID-based principal. */
public class WebIdPrincipal implements JsonWebToken {

    private static final Logger LOGGER = getLogger(WebIdPrincipal.class);

    private final JsonWebToken jwt;
    private final String webid;

    /**
     * Create a WebID-based principal from a JWT.
     * @param jwt the JWT
     */
    public WebIdPrincipal(final JsonWebToken jwt) {
        this.jwt = jwt;
        this.webid = getWebId(jwt);
        LOGGER.debug("Using webid: {}", webid);
    }

    @Override
    public <T> T getClaim(final String claim) {
        return jwt.getClaim(claim);
    }

    @Override
    public Set<String> getClaimNames() {
        return jwt.getClaimNames();
    }

    @Override
    public String getName() {
        return webid;
    }

    /**
     * Get the agent from the subject of a token, which must be an absolute URI.
     *
     * @param jwt the JWT
     * @return the URI of the agent, or null if there is none
     */
    static String getWebId(final JsonWebToken jwt) {
        final String subject = jwt.getSubject();
        if (subject != null) {
            try {
                return new URI(subject).isAbsolute() ? subject : null;
            } catch (final URISyntaxException ex) {
                LOGGER.debug("The subject of the token is not a URI: {}", ex.getMessage());
            }
        }
        return null;
    }
}

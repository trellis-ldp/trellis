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
package org.trellisldp.ldp;

import static jakarta.ws.rs.core.UriBuilder.fromPath;
import static jakarta.ws.rs.core.UriBuilder.fromUri;
import static java.util.Collections.emptyList;
import static org.trellisldp.api.TrellisUtils.normalizePath;
import static org.trellisldp.http.HttpConstants.ACL;
import static org.trellisldp.http.HttpConstants.EXT;
import static org.trellisldp.http.HttpConstants.TIMEMAP;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;

import org.trellisldp.http.ResourceAddressing;
import org.trellisldp.http.TrellisRequest;

/**
 * The LDP protocol uses query parameters for the parts of a resource: {@code ?ext=} and {@code ?version=}.
 */
@ApplicationScoped
public class LdpAddressing implements ResourceAddressing {

    @Override
    public boolean isAclRequest(final UriInfo uriInfo) {
        return uriInfo.getQueryParameters().getOrDefault(EXT, emptyList()).contains(ACL);
    }

    @Override
    public Optional<URI> getAclUrl(final String path) {
        return Optional.of(fromPath(path).queryParam(EXT, ACL).build());
    }

    @Override
    public String getTimemapUrl(final String identifier) {
        return identifier + "?ext=" + TIMEMAP;
    }

    @Override
    public String getVersionUrl(final String identifier, final Instant time) {
        return identifier + "?version=" + time.getEpochSecond();
    }

    /**
     * Build a canonical url for a resource.
     * @param req the trellis request
     * @param baseUrl the base url
     * @return an absolute URL
     */
    public static String buildResourceUrl(final TrellisRequest req, final String baseUrl) {
        return fromUri(baseUrl).path(normalizePath(req.getPath()) + (req.hasTrailingSlash() ? "/" : "")).build()
            .toString();
    }
}

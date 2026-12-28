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

import static jakarta.ws.rs.core.HttpHeaders.LINK;
import static java.util.Collections.emptyList;
import static org.trellisldp.http.HttpConstants.EXT;
import static org.trellisldp.http.HttpConstants.SLUG;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.UriInfo;

import org.trellisldp.http.TrellisRequest;
import org.trellisldp.http.Version;
import org.trellisldp.vocabulary.LDP;

/**
 * An HTTP request with the headers and query parameters that are specific to LDP.
 */
public class LdpRequest extends TrellisRequest {

    private final MultivaluedMap<String, String> parameters;

    /**
     * Bundle together some request contexts.
     * @param request the Request object
     * @param uriInfo the URI information
     * @param headers the HTTP headers
     */
    public LdpRequest(final Request request, final UriInfo uriInfo, final HttpHeaders headers) {
        this(request, uriInfo, headers, null);
    }

    /**
     * Bundle together some request contexts.
     * @param request the Request object
     * @param uriInfo the URI information
     * @param headers the HTTP headers
     * @param secCtx the security context
     */
    public LdpRequest(final Request request, final UriInfo uriInfo, final HttpHeaders headers,
            final SecurityContext secCtx) {
        super(request, uriInfo, headers, secCtx);
        this.parameters = uriInfo.getQueryParameters();
    }

    /**
     * Get the slug header.
     *
     * @return the decoded value of the slug header
     */
    public String getSlug() {
        final Slug slug = Slug.valueOf(getHeaders().getFirst(SLUG));
        if (slug != null && !slug.getValue().isEmpty()) {
            return slug.getValue();
        }
        return null;
    }

    /**
     * Get the first LDP Link header.
     *
     * @return the first LDP Link header
     */
    public Link getLink() {
        for (final String header : getHeaders().getOrDefault(LINK, emptyList())) {
            final Link link = Link.valueOf(header);
            if (Link.TYPE.equals(link.getRel())) {
                final String uri = link.getUri().toString();
                if (uri.startsWith(LDP.getNamespace()) && !uri.equals(LDP.Resource.getURI())) {
                    return link;
                }
            }
        }
        return null;
    }

    /**
     * Get the version value.
     *
     * @return the version query parameter
     */
    public Version getVersion() {
        return Version.valueOf(parameters.getFirst("version"));
    }

    /**
     * Get the ext value.
     *
     * @return the ext query parameter
     */
    public String getExt() {
        return parameters.getFirst(EXT);
    }
}

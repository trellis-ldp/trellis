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

import static jakarta.ws.rs.HttpMethod.DELETE;
import static jakarta.ws.rs.HttpMethod.GET;
import static jakarta.ws.rs.HttpMethod.HEAD;
import static jakarta.ws.rs.HttpMethod.OPTIONS;
import static jakarta.ws.rs.HttpMethod.PATCH;
import static jakarta.ws.rs.HttpMethod.POST;
import static jakarta.ws.rs.HttpMethod.PUT;
import static jakarta.ws.rs.core.HttpHeaders.ALLOW;
import static jakarta.ws.rs.core.MediaType.WILDCARD;
import static jakarta.ws.rs.core.Response.Status.GONE;
import static java.util.Collections.emptySortedSet;
import static java.util.stream.Collectors.joining;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.http.HttpConstants.ACCEPT_PATCH;
import static org.trellisldp.http.HttpConstants.ACCEPT_POST;
import static org.trellisldp.http.impl.HttpUtils.exists;
import static org.trellisldp.http.impl.HttpUtils.isContainer;
import static org.trellisldp.http.impl.HttpUtils.sha256Hex;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotAllowedException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.Response.ResponseBuilder;

import java.time.Instant;
import java.util.List;
import java.util.SortedSet;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.riot.Lang;
import org.apache.jena.sparql.core.Quad;
import org.trellisldp.api.Resource;
import org.trellisldp.api.Session;
import org.trellisldp.http.HttpSession;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.TrellisRequest;

/**
 * The things that every handler needs to know about one request.
 *
 * @param request the request
 * @param services the Trellis services
 * @param addressing the URLs of the server
 * @param path the requested path
 * @param baseUrl the base URL of the server, with a trailing slash
 * @param versioning whether the server keeps the versions of resources
 */
record RequestContext(TrellisRequest request, ServiceBundler services, LwsAddressing addressing, LwsPath path,
        String baseUrl, boolean versioning) {

    /**
     * Find the resource that the path refers to.
     *
     * @return the resource. For a version, this is the resource as it was at that time. For any other auxiliary
     *      resource, this is the resource that it belongs to. For the storage, this is its root container
     * @throws ClientErrorException if there is no such resource
     */
    Resource findResource() {
        if (path.type() == LwsPath.Type.OPERATION) {
            // Operations are not stored as resources. Only the handler of their status can read them
            throw new NotAllowedException(GET, new String[] {HEAD, OPTIONS});
        }
        // The versions of a deleted resource are not available either
        final Resource resource = getExisting(getIdentifier());
        final boolean found = switch (path.type()) {
            case RESOURCE, DESCRIPTION, LINKSET, STORAGE, STORAGE_REDIRECT -> true;
            case EXTENSION -> hasTriples(resource, getExtensionGraph());
            case TIMEMAP -> !getVersions().isEmpty();
            case VERSION -> getVersions().contains(getVersionTime());
            case PAGE -> isContainer(resource.getInteractionModel());
            case OPERATION -> false;
        };
        if (!found) {
            throw new NotFoundException();
        }
        return path.type() == LwsPath.Type.VERSION ? getVersion() : resource;
    }

    /**
     * Get the times of the versions of the requested resource.
     *
     * @return the times. This is empty if the server does not keep versions
     */
    SortedSet<Instant> getVersions() {
        return versioning ? services.getMementoService().mementos(getIdentifier()) : emptySortedSet();
    }

    /**
     * Get a resource from the storage layer.
     *
     * @param identifier the identifier of the resource
     * @return the resource
     * @throws ClientErrorException if the resource does not exist
     */
    Resource getExisting(final Node identifier) {
        final Resource resource = services.getResourceService().get(identifier);
        if (Resource.SpecialResources.MISSING_RESOURCE.equals(resource)) {
            throw new NotFoundException();
        } else if (Resource.SpecialResources.DELETED_RESOURCE.equals(resource)) {
            throw new ClientErrorException(GONE);
        }
        return resource;
    }

    /**
     * Check that the requested resource supports a method.
     *
     * @param resource the resource
     * @param method the method
     * @throws NotAllowedException if the resource does not support the method
     */
    void checkMethod(final Resource resource, final String method) {
        final List<String> allowed = allowedMethods(resource);
        if (!allowed.contains(method)) {
            throw new NotAllowedException(allowed.get(0), allowed.stream().skip(1).toArray(String[]::new));
        }
    }

    /**
     * Add the headers that tell a client which requests the resource supports.
     *
     * @param builder the response
     * @param resource the resource
     */
    void addMethods(final ResponseBuilder builder, final Resource resource) {
        final List<String> allowed = allowedMethods(resource);
        builder.header(ALLOW, String.join(",", allowed));
        if (allowed.contains(POST)) {
            // The content of a data resource can have any media type
            builder.header(ACCEPT_POST, WILDCARD);
        }
        if (allowed.contains(PATCH)) {
            builder.header(ACCEPT_PATCH, path.type() == LwsPath.Type.LINKSET ? LinksetPatch.MEDIA_TYPE.toString()
                    : services.getIOService().supportedUpdateSyntaxes().stream()
                    .map(Lang::getHeaderString).collect(joining(",")));
        }
    }

    Node getExtensionGraph() {
        return path.value().flatMap(addressing::getExtensionGraph).orElseThrow(NotFoundException::new);
    }

    String getStorageUrl() {
        return baseUrl + path.storage();
    }

    String getResourceUrl() {
        return baseUrl + path.resource();
    }

    /**
     * Get the URL of a stored resource.
     *
     * @param identifier the identifier of the resource
     * @return the URL
     */
    String getUrl(final Node identifier) {
        return services.getResourceService().toExternal(addressing.toLwsIdentifier(identifier), baseUrl).getURI();
    }

    /**
     * Get the URL that clients see for a stored URL.
     *
     * @param url the URL
     * @return the URL, which is different only for a resource on this server
     */
    String toExternal(final String url) {
        return services.getResourceService().toExternal(createIRI(url), baseUrl).getURI();
    }

    /**
     * Get the URL to store for a URL from a client.
     *
     * @param url the URL
     * @return the URL, which is different only for a resource on this server
     */
    String toInternal(final String url) {
        return services.getResourceService().toInternal(createIRI(url), baseUrl).getURI();
    }

    /**
     * Get the session of the agent that made the request.
     *
     * @return the session
     */
    Session getSession() {
        return HttpSession.from(request.getSecurityContext());
    }

    static EntityTag getEntityTag(final Resource resource) {
        return getEntityTag(resource.getRevision());
    }

    static EntityTag getEntityTag(final String revision) {
        return new EntityTag(sha256Hex(revision));
    }

    /**
     * Get the entity tag of the requested page of a container listing.
     *
     * @param container the container
     * @return the entity tag, which is different for each page
     */
    EntityTag getPageEntityTag(final Resource container) {
        return getEntityTag(container.getRevision() + "/" + path.value().orElseThrow());
    }

    /**
     * Get the identifier of the last member before the requested page of a container listing.
     *
     * @return the identifier, or null if the request is not for a later page
     */
    Node getPageCursor() {
        if (path.type() != LwsPath.Type.PAGE) {
            return null;
        }
        return services.getResourceService().getResourceIdentifier(baseUrl,
                path.storage() + addressing.getRootPath() + path.value().orElseThrow());
    }

    static boolean hasTriples(final Resource resource, final Node graph) {
        try (final Stream<Quad> quads = resource.stream(graph)) {
            return quads.findAny().isPresent();
        }
    }

    Node getIdentifier() {
        return services.getResourceService().getResourceIdentifier(baseUrl, path.resource());
    }

    private Instant getVersionTime() {
        return Instant.ofEpochSecond(Long.parseLong(path.value().orElseThrow()));
    }

    private Resource getVersion() {
        final Resource version = services.getMementoService().get(getIdentifier(), getVersionTime());
        if (!exists(version)) {
            throw new NotFoundException();
        }
        return version;
    }

    private List<String> allowedMethods(final Resource resource) {
        if (path.type() == LwsPath.Type.STORAGE || path.type() == LwsPath.Type.STORAGE_REDIRECT) {
            return List.of(GET, HEAD);
        } else if (path.type() == LwsPath.Type.DESCRIPTION || path.type() == LwsPath.Type.LINKSET) {
            return List.of(GET, HEAD, OPTIONS, PUT, PATCH);
        } else if (path.type() != LwsPath.Type.RESOURCE) {
            return List.of(GET, HEAD, OPTIONS);
        } else if (addressing.isRoot(path)) {
            return List.of(GET, HEAD, OPTIONS, POST);
        } else if (isContainer(resource.getInteractionModel())) {
            return List.of(GET, HEAD, OPTIONS, POST, DELETE);
        }
        return List.of(GET, HEAD, OPTIONS, PUT, DELETE);
    }
}

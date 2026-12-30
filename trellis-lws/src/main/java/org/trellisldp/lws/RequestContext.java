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
import static java.util.stream.Stream.concat;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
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
import org.trellisldp.http.HttpSession;
import org.trellisldp.http.ServiceBundler;
import org.trellisldp.http.TrellisRequest;
import org.trellisldp.vocabulary.LDP;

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

    private static final String SLASH = "/";
    private static final String ROOT_IDENTIFIER = TRELLIS_DATA_PREFIX + LwsAddressing.ROOT;

    /**
     * Find the resource that the path refers to.
     *
     * @return the resource. For a version, this is the resource as it was at that time. For any other auxiliary
     *      resource, this is the resource that it belongs to
     * @throws ClientErrorException if there is no such resource
     */
    Resource findResource() {
        // The versions of a deleted resource are not available either
        final Resource resource = getExisting(getIdentifier());
        final boolean found = switch (path.type()) {
            case RESOURCE -> true;
            // An RDF source is its own description
            case DESCRIPTION -> !LDP.RDFSource.equals(resource.getInteractionModel());
            case EXTENSION -> hasTriples(resource, getExtensionGraph());
            case TIMEMAP -> !getVersions().isEmpty();
            case VERSION -> getVersions().contains(getVersionTime());
            case LINKSET, PAGE -> false;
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
            builder.header(ACCEPT_POST, concat(services.getIOService().supportedReadSyntaxes().stream()
                        .map(Lang::getHeaderString), Stream.of(WILDCARD)).collect(joining(",")));
        }
        if (allowed.contains(PATCH)) {
            builder.header(ACCEPT_PATCH, services.getIOService().supportedUpdateSyntaxes().stream()
                    .map(Lang::getHeaderString).collect(joining(",")));
        }
    }

    Node getExtensionGraph() {
        return path.value().flatMap(addressing::getExtensionGraph).orElseThrow(NotFoundException::new);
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
        return services.getResourceService().toExternal(toLwsIdentifier(identifier), baseUrl).getURI();
    }

    /**
     * Get the agent that made the request.
     *
     * @return the identifier of the agent
     */
    Node getAgent() {
        return HttpSession.from(request.getSecurityContext()).getAgent();
    }

    static EntityTag getEntityTag(final Resource resource) {
        return new EntityTag(sha256Hex(resource.getRevision()));
    }

    static boolean hasTriples(final Resource resource, final Node graph) {
        try (final Stream<Quad> quads = resource.stream(graph)) {
            return quads.findAny().isPresent();
        }
    }

    /**
     * Correct an identifier from the storage layer.
     *
     * <p>The storage layer can add a slash to the identifier of a container, as LDP does. In LWS, only the root
     * container ends with a slash.
     *
     * @param node an identifier
     * @return the identifier that corresponds to the URL of the resource
     */
    static Node toLwsIdentifier(final Node node) {
        if (!node.isURI()) {
            return node;
        }
        final String uri = node.getURI();
        if (ROOT_IDENTIFIER.equals(uri + SLASH)) {
            return createIRI(ROOT_IDENTIFIER);
        }
        if (uri.startsWith(ROOT_IDENTIFIER) && uri.endsWith(SLASH) && !ROOT_IDENTIFIER.equals(uri)) {
            return createIRI(uri.substring(0, uri.length() - 1));
        }
        return node;
    }

    private Node getIdentifier() {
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
        if (path.type() == LwsPath.Type.DESCRIPTION) {
            return List.of(GET, HEAD, OPTIONS, PUT, PATCH);
        } else if (path.type() != LwsPath.Type.RESOURCE) {
            return List.of(GET, HEAD, OPTIONS);
        } else if (LwsAddressing.ROOT.equals(path.resource())) {
            return List.of(GET, HEAD, OPTIONS, POST);
        } else if (isContainer(resource.getInteractionModel())) {
            return List.of(GET, HEAD, OPTIONS, POST, DELETE);
        } else if (LDP.NonRDFSource.equals(resource.getInteractionModel())) {
            return List.of(GET, HEAD, OPTIONS, PUT, DELETE);
        }
        return List.of(GET, HEAD, OPTIONS, PUT, PATCH, DELETE);
    }
}

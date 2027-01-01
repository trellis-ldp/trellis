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

import static jakarta.ws.rs.HttpMethod.POST;
import static jakarta.ws.rs.core.HttpHeaders.LINK;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.created;
import static jakarta.ws.rs.core.Response.status;
import static java.util.UUID.randomUUID;
import static java.util.stream.Collectors.toSet;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.Link;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;

import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Creates a resource in a container.
 */
@ApplicationScoped
class PostHandler {

    // One header can hold several links
    private static final Pattern LINK_SEPARATOR = Pattern.compile(",\\s*(?=<)");

    private static final Set<String> CONTAINER_TYPES = Set.of(LDP.Container.getURI(), LDP.BasicContainer.getURI());
    private static final Set<String> SUPPORTED_TYPES = Set.of(LDP.Container.getURI(), LDP.BasicContainer.getURI(),
            LDP.Resource.getURI(), ResourceTypes.LWS_DATA_RESOURCE);

    @Inject
    ResourceService resourceService;

    @Inject
    ChangeRecorder recorder;

    /**
     * Create the resource.
     *
     * @param context the request
     * @param body the request body
     * @return the response
     */
    Response create(final RequestContext context, final InputStream body) {
        final Resource parent = context.findResource();
        context.checkMethod(parent, POST);

        final boolean container = isContainerRequested(context);
        final RequestEntity entity = new RequestEntity(context, body);
        final String url = context.addressing().getResourceUrl(context.getStorageUrl(), randomUUID());
        final Node identifier = resourceService.getResourceIdentifier(context.baseUrl(),
                url.substring(context.baseUrl().length()));

        if (container) {
            // The server manages containers, so there is no content to store. Clients can only write the description.
            entity.checkEmpty("A container is created without a request body. Change its description instead");
            store(context, parent, Metadata.builder(identifier).interactionModel(LDP.BasicContainer));
        } else {
            // The content is stored exactly as it is, whatever its media type
            entity.storeBinary(identifier, entity.getContentType(), binary -> store(context, parent,
                        Metadata.builder(identifier).interactionModel(LDP.NonRDFSource).binary(binary)));
        }

        final ResponseBuilder builder = created(URI.create(url));
        ResourceTypes.getTypes(container ? LDP.BasicContainer : LDP.NonRDFSource)
            .forEach(type -> builder.link(type, Link.TYPE));
        return builder.build();
    }

    private void store(final RequestContext context, final Resource parent, final Metadata.Builder metadata) {
        // In a database, this locks the parent until the end of the transaction. The parent could have been deleted
        // before that, so check it again: a resource must always have a parent.
        resourceService.touch(parent.getIdentifier());
        final Resource container = context.getExisting(parent.getIdentifier());

        final Metadata md = metadata.container(parent.getIdentifier()).agent(context.getSession().getAgent()).build();
        // A new resource has an empty description
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            resourceService.create(md, dataset);
        } finally {
            dataset.close();
        }
        recorder.created(context, md.getIdentifier(), md.getInteractionModel());
        recorder.membersChanged(context, container);
    }

    /**
     * Check whether the Link headers ask for a container. Any other resource is a data resource.
     */
    private static boolean isContainerRequested(final RequestContext context) {
        final Set<String> types = getRequestedTypes(context);
        if (!SUPPORTED_TYPES.containsAll(types)) {
            throw new BadRequestException("Unsupported resource type", status(BAD_REQUEST)
                    .link(Trellis.UnsupportedInteractionModel.getURI(), LDP.constrainedBy.getURI()).build());
        }
        final boolean container = types.stream().anyMatch(CONTAINER_TYPES::contains);
        if (container && types.contains(ResourceTypes.LWS_DATA_RESOURCE)) {
            throw new BadRequestException("The Link headers have conflicting resource types");
        }
        return container;
    }

    private static Set<String> getRequestedTypes(final RequestContext context) {
        final List<String> headers = context.request().getHeaders().getOrDefault(LINK, List.of());
        try {
            return headers.stream().flatMap(LINK_SEPARATOR::splitAsStream).map(Link::valueOf)
                .filter(link -> link.getRels().contains(Link.TYPE)).map(link -> link.getUri().toString())
                .map(ResourceTypes::toLdpType)
                // Types from other vocabularies have no meaning for the server
                .filter(uri -> uri.startsWith(LDP.getNamespace()) || uri.startsWith(ResourceTypes.LWS_NAMESPACE))
                .collect(toSet());
        } catch (final IllegalArgumentException ex) {
            throw new BadRequestException("Invalid Link header", ex);
        }
    }
}

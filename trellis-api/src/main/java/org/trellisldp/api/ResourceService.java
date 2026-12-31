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
package org.trellisldp.api;

import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.trellisldp.api.TrellisUtils.TRELLIS_BNODE_PREFIX;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.createIRI;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;

/**
 * The ResourceService provides methods for creating, retrieving and manipulating Trellis resources.
 *
 * @implSpec Implementations should take care to provide any initialization needed, in a constructor or methods
 *           managed by an external framework (e.g. using {@code PostConstruct}). This may or may not include
 *           actions in external systems like databases, which may be better managed elsewhere.
 */
public interface ResourceService extends RetrievalService<Resource> {

    /**
     * Create a resource in the server.
     *
     * @implSpec the default implementation of this method is to proxy create requests to the {@link #replace} method.
     * @param metadata metadata for the new resource
     * @param dataset the dataset to be persisted
     * @throws TrellisRuntimeException if the data could not be stored
     */
    default void create(final Metadata metadata, final DatasetGraph dataset) {
        replace(metadata, dataset);
    }

    /**
     * Replace a resource in the server.
     *
     * @param metadata metadata for the resource
     * @param dataset the dataset to be persisted
     * @throws TrellisRuntimeException if the data could not be stored
     */
    void replace(Metadata metadata, DatasetGraph dataset);

    /**
     * Delete a resource from the server.
     *
     * @param metadata metadata for the resource
     * @throws StorageConflictException if the resource is a container that has members
     * @throws TrellisRuntimeException if the resource could not be deleted
     */
    void delete(Metadata metadata);

    /**
     * @param identifier the identifier under which to persist a dataset
     * @param dataset a dataset to persist
     * @throws TrellisRuntimeException if the data could not be stored
     */
    void add(Node identifier, DatasetGraph dataset);

    /**
     * Skolemize a blank node.
     *
     * @param term the RDF term
     * @return a skolemized node, if a blank node; otherwise the original term
     */
    default Node skolemize(final Node term) {
        if (term != null && term.isBlank()) {
            return createIRI(TRELLIS_BNODE_PREFIX + term.getBlankNodeLabel());
        }
        return term;
    }

    /**
     * Un-skolemize a blank node.
     *
     * @param term the RDF term
     * @return a blank node, if a previously-skolemized node; otherwise the original term
     */
    default Node unskolemize(final Node term) {
        if (term != null && term.isURI()) {
            final String iri = term.getURI();
            if (iri.startsWith(TRELLIS_BNODE_PREFIX)) {
                return createBlankNode(iri.substring(TRELLIS_BNODE_PREFIX.length()));
            }
        }
        return term;
    }

    /**
     * Return an "internal" representation of an RDF term.
     *
     * @param term the RDF term
     * @param baseUrl the base URL of the domain
     * @return the "internal" RDF term
     */
    default Node toInternal(final Node term, final String baseUrl) {
        if (term != null && term.isURI()) {
            final String iri = term.getURI();
            if (iri.startsWith(baseUrl)) {
                return createIRI(TRELLIS_DATA_PREFIX + iri.substring(baseUrl.length()));
            }
        }
        return term;
    }

    /**
     * Return an "external" representation of an RDF term.
     *
     * @param term the RDF term
     * @param baseUrl the base URL of the domain
     * @return the "external" RDF term
     */
    default Node toExternal(final Node term, final String baseUrl) {
        if (term != null && term.isURI()) {
            final String iri = term.getURI();
            if (iri.startsWith(TRELLIS_DATA_PREFIX)) {
                return createIRI(baseUrl + iri.substring(TRELLIS_DATA_PREFIX.length()));
            }
        }
        return term;
    }

    /**
     * Get a resource identifier from a request URL.
     *
     * @implSpec the default implementation of this method removes the base URL from the internal identifier.
     * @param path the request path
     * @param baseUrl the request base URL
     * @return the Trellis resource identifier
     */
    default Node getResourceIdentifier(final String baseUrl, final String path) {
        return TrellisUtils.buildTrellisIdentifier(path);
    }

    /**
     * Update the modification date of the provided resource.
     *
     * @apiNote In general, when this method is called, it can be expected that the target resource
     *          will already exist. In cases where that resource does not already exist, an implementation
     *          may choose to throw an exception, log an error or simply do nothing.
     * @param identifier the identifier of the resource
     */
    void touch(Node identifier);

    /**
     * Get the members of a container, one page at a time.
     *
     * <p>Members are sorted by the code points of their identifiers. To read the next page, pass the identifier of the
     * last member of the previous page. That member does not need to exist any more. A member that stays in the
     * container while a client reads every page appears exactly once.
     *
     * @apiNote To find out whether there is another page, ask for one more member than the page holds.
     * @param identifier the identifier of the container
     * @param after only return members that sort after this identifier, or null to start with the first member
     * @param limit the maximum number of members to return, which must be positive
     * @return the members, or an empty list if there are none or if the resource is not a container
     */
    List<ContainerMember> getMembers(Node identifier, Node after, int limit);

    /**
     * Count the members of a container.
     *
     * @param identifier the identifier of the container
     * @return the number of members, or zero if the resource is not a container
     */
    long countMembers(Node identifier);

    /**
     * Get some of the user-managed properties of several resources.
     *
     * <p>Only triples about the resources themselves are included: the subject is exactly one of the identifiers, and
     * the triple comes from the resource with that identifier.
     *
     * @param identifiers the identifiers of the resources
     * @param predicates the properties to read
     * @return the triples, in any order. A resource that does not exist or has none of the properties is left out
     */
    List<Triple> getProperties(Collection<Node> identifiers, Collection<Node> predicates);

    /**
     * Return a collection of interaction models supported by this Resource Service.
     *
     * @return a set of supported interaction models
     */
    Set<Node> supportedInteractionModels();

    /**
     * An identifier generator.
     *
     * @return a new identifier
     */
    String generateIdentifier();
}

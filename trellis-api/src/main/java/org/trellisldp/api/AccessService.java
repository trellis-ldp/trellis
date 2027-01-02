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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.apache.jena.graph.Node;

/**
 * A service that stores access requests and access grants, and finds the permissions that the grants contain.
 *
 * <p>Each one is stored as the document that clients receive, and as permissions that are quick to search. Only the
 * permissions of grants are used to decide whether a client can use a resource.
 */
public interface AccessService {

    /**
     * Store an access request.
     *
     * @param request the document
     * @param permissions every permission in the document, with targets that might not exist
     * @throws StorageConflictException if the storage does not exist, in which case nothing is stored
     */
    void createRequest(AccessDocument request, List<GrantPermission> permissions);

    /**
     * Get an access request.
     *
     * @param storage the identifier of the root container of the storage
     * @param identifier the identifier of the request
     * @param agent the agent who reads the request, or null for full access
     * @return the request, unless it does not exist in this storage or is not for this agent
     */
    Optional<AccessDocument> getRequest(Node storage, UUID identifier, Node agent);

    /**
     * List access requests in the order of their identifiers.
     *
     * @param storage the identifier of the root container of the storage
     * @param agent the agent who reads the requests, or null for full access
     * @param filter the filter
     * @param after only include requests with identifiers after this one, or null to start from the beginning
     * @param limit the maximum number of requests
     * @return the requests that match the filter and are for this agent
     */
    List<AccessDocument> getRequests(Node storage, Node agent, AccessFilter filter, UUID after, int limit);

    /**
     * Count access requests.
     *
     * @param storage the identifier of the root container of the storage
     * @param agent the agent who reads the requests, or null for full access
     * @param filter the filter
     * @return the number of requests that {@link #getRequests} would return without a limit
     */
    long countRequests(Node storage, Node agent, AccessFilter filter);

    /**
     * Delete an access request. Nothing happens if the request does not exist in this storage.
     *
     * @param storage the identifier of the root container of the storage
     * @param identifier the identifier of the request
     */
    void deleteRequest(Node storage, UUID identifier);

    /**
     * Store an access grant.
     *
     * @param grant the document
     * @param permissions every permission in the document
     * @throws StorageConflictException if a target does not exist or is not in the storage, in which case nothing is
     *         stored
     */
    void createGrant(AccessDocument grant, List<GrantPermission> permissions);

    /**
     * Get an access grant.
     *
     * @param storage the identifier of the root container of the storage
     * @param identifier the identifier of the grant
     * @param viewer the agent who reads the grant, or null for full access
     * @return the grant, unless it does not exist in this storage, was revoked or is not visible to the viewer
     */
    Optional<AccessDocument> getGrant(Node storage, UUID identifier, AccessViewer viewer);

    /**
     * List access grants in the order of their identifiers.
     *
     * @param storage the identifier of the root container of the storage
     * @param viewer the agent who reads the grants, or null for full access
     * @param filter the filter
     * @param after only include grants with identifiers after this one, or null to start from the beginning
     * @param limit the maximum number of grants
     * @return the grants that match the filter, were not revoked and are visible to the viewer
     */
    List<AccessDocument> getGrants(Node storage, AccessViewer viewer, AccessFilter filter, UUID after, int limit);

    /**
     * Count access grants.
     *
     * @param storage the identifier of the root container of the storage
     * @param viewer the agent who reads the grants, or null for full access
     * @param filter the filter
     * @return the number of grants that {@link #getGrants} would return without a limit
     */
    long countGrants(Node storage, AccessViewer viewer, AccessFilter filter);

    /**
     * Revoke an access grant, so that its permissions no longer apply. The storage layer keeps the grant and the time
     * at which it was revoked. This has no effect if the grant does not exist in this storage or was already revoked.
     *
     * @param storage the identifier of the root container of the storage
     * @param identifier the identifier of the grant
     */
    void revokeGrant(Node storage, UUID identifier);

    /**
     * Find the permissions that apply to a resource and an agent. These include the permissions for everyone, and those
     * for a collection that contains the resource. The constraints are not evaluated.
     *
     * @param resource the identifier of the resource
     * @param agent the agent
     * @return the permissions from grants that were not revoked, which are empty if the resource does not exist
     */
    List<AccessPermission> getPermissions(Node resource, Node agent);
}

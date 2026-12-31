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

import static java.util.Collections.emptySet;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;
import static java.util.Optional.ofNullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.jena.graph.Node;

/**
 * Metadata values used for resource composition.
 */
public final class Metadata {

    private final Node identifier;
    private final Node ixnModel;
    private final Node container;
    private final Node memberRelation;
    private final Node membershipResource;
    private final Node memberOfRelation;
    private final Node insertedContentRelation;
    private final Node agent;
    private final BinaryMetadata binary;
    private final Set<Node> graphNames;
    private final String revision;
    private final Map<String, String> properties;
    private final String linkset;

    /**
     * A Metadata-bearing data structure for use with resource manipulation.
     *
     * @param identifier the identifier
     * @param ixnModel the interaction model
     * @param container a container identifier, may be {@code null}
     * @param membershipResource an LDP membershipResource, may be {@code null}
     * @param memberRelation an LDP hasMemberRelation predicate, may be {@code null}
     * @param memberOfRelation an LDP isMemberOfRelation predicate, may be {@code null}
     * @param insertedContentRelation an LDP insertedContentRelation, may be {@code null}
     * @param agent the agent associated with the operation, may be {@code null}
     * @param binary metadata about a BinaryMetadata, may be {@code null}
     * @param revision a revision value, may be {@code null}. This value may be used by a
     *          {@link ResourceService} implementation for additional concurrency control.
     *          This value would typically be used in tandem with the {@link Resource#getRevision}
     *          method.
     * @param graphNames a collection of metadata graphNames
     * @param properties a collection of additional properties
     * @param linkset the links that clients manage, as JSON, may be {@code null}
     */
    private Metadata(final Node identifier, final Node ixnModel, final Node container, final Node membershipResource,
            final Node memberRelation, final Node memberOfRelation, final Node insertedContentRelation,
            final Node agent, final BinaryMetadata binary, final String revision, final Set<Node> graphNames,
            final Map<String, String> properties, final String linkset) {
        this.identifier = requireNonNull(identifier, "Identifier cannot be null!");
        this.ixnModel = requireNonNull(ixnModel, "Interaction model cannot be null!");
        this.container = container;
        this.membershipResource = membershipResource;
        this.memberRelation = memberRelation;
        this.memberOfRelation = memberOfRelation;
        this.insertedContentRelation = insertedContentRelation;
        this.agent = agent;
        this.binary = binary;
        this.revision = revision;
        this.graphNames = graphNames;
        this.properties = properties;
        this.linkset = linkset;
    }

    /**
     * A mutable builder for a {@link Metadata} object.
     *
     * @param identifier the resource identifier
     * @return a builder for a {@link Metadata} object
     */
    public static Builder builder(final Node identifier) {
        return new Builder(identifier);
    }

    /**
     * A mutable builder for a {@link Metadata} object.
     *
     * @param r the resource
     * @return a builder for a {@link Metadata} object
     */
    public static Builder builder(final Resource r) {
        return builder(r.getIdentifier()).interactionModel(r.getInteractionModel())
                        .revision(r.getRevision()).metadataGraphNames(r.getMetadataGraphNames())
                        .container(r.getContainer().orElse(null))
                        .binary(r.getBinaryMetadata().orElse(null))
                        .memberRelation(r.getMemberRelation().orElse(null))
                        .membershipResource(r.getMembershipResource().orElse(null))
                        .memberOfRelation(r.getMemberOfRelation().orElse(null))
                        .insertedContentRelation(r.getInsertedContentRelation().orElse(null))
                        .linkset(r.getLinkset().orElse(null));
    }

    /**
     * Get an identifier for this metadata.
     *
     * @return the identifier
     */
    public Node getIdentifier() {
        return identifier;
    }

    /**
     * Get the LDP interaction model for this metadata.
     *
     * @return the interaction model
     */
    public Node getInteractionModel() {
        return ixnModel;
    }

    /**
     * Get the container for this resource.
     *
     * @apiNote returning an empty Optional should indicate here that the resource is not contained by any parent
     *          resource. This may be because it is a root resource and therefore not contained by any other resource.
     *          Alternatively, it could mean that a PUT operation was used to create the resource.
     * @return the identifier for a container, if one exists.
     */
    public Optional<Node> getContainer() {
        return ofNullable(container);
    }

    /**
     * Retrieve the agent associated with this opertation, if known.
     * @return the agent identified with a WebID
     */
    public Optional<Node> getAgent() {
        return ofNullable(agent);
    }

    /**
     * Retrieve the membership resource if this is an LDP Direct or Indirect container.
     *
     * @implSpec Other LDP resource types will always return an empty {@link Optional} value
     * @return the membership resource
     */
    public Optional<Node> getMembershipResource() {
        return ofNullable(membershipResource);
    }

    /**
     * Retrieve the member relation if this is an LDP Direct or Indirect container.
     *
     * @implSpec Other LDP resource types will always return an empty {@link Optional} value
     * @return the ldp:hasMemberRelation IRI
     */
    public Optional<Node> getMemberRelation() {
        return ofNullable(memberRelation);
    }

    /**
     * Retrieve the member of relation IRI.
     *
     * @implSpec Other LDP resource types will always return an empty {@link Optional} value
     * @return the ldp:isMemberOfRelation IRI
     */
    public Optional<Node> getMemberOfRelation() {
        return ofNullable(memberOfRelation);
    }

    /**
     * Retrieve the inserted content relation if this is an LDP Indirect container.
     *
     * @implSpec Other LDP resource types will always return an empty {@link Optional} value
     * @return the inserted content relation
     */
    public Optional<Node> getInsertedContentRelation() {
        return ofNullable(insertedContentRelation);
    }

    /**
     * Retrieve the binary metadata if this is an LDP NonRDFSource.
     * @implSpec Other LDP resource types will always return an empty {@link Optional} value
     * @return the binary metadata
     */
    public Optional<BinaryMetadata> getBinary() {
        return ofNullable(binary);
    }

    /**
     * Retrieve the associated metadata graph names.
     * @return any associated metadata graph names
     */
    public Set<Node> getMetadataGraphNames() {
        return graphNames;
    }

    /**
     * Retrieve the revision value, if one exists.
     * @return a unique revision value, representing the state of the resource
     */
    public Optional<String> getRevision() {
        return ofNullable(revision);
    }

    /**
     * Retrieve any additional properties.
     * @return an immutable collection of properties
     */
    public Map<String, String> getProperties() {
        return properties;
    }

    /**
     * Retrieve the links that clients manage for this resource, if there are any.
     *
     * @see Resource#getLinkset
     * @return a linkset, serialized as {@code application/linkset+json}
     */
    public Optional<String> getLinkset() {
        return ofNullable(linkset);
    }

    /**
     * A mutable builder for a {@link Metadata} object.
     */
    public static final class Builder {
        private final Node identifier;
        private Node ixnModel;
        private Node container;
        private Node memberRelation;
        private Node membershipResource;
        private Node memberOfRelation;
        private Node insertedContentRelation;
        private Node agent;
        private BinaryMetadata binary;
        private String revision;
        private Set<Node> graphNames = emptySet();
        private Map<String, String> properties = new HashMap<>();
        private String linkset;

        /**
         * Create a Metadata builder with the provided identifier.
         * @param identifier the identifier
         */
        private Builder(final Node identifier) {
            this.identifier = requireNonNull(identifier, "Identifier cannot be null!");
        }

        /**
         * Set the LDP interaction model.
         * @param ixnModel the interaction model
         * @return this builder
         */
        public Builder interactionModel(final Node ixnModel) {
            this.ixnModel = ixnModel;
            return this;
        }

        /**
         * Set the container value.
         * @param container the container identifier
         * @return this builder
         */
        public Builder container(final Node container) {
            this.container = container;
            return this;
        }

        /**
         * Set the member relation value.
         * @param memberRelation the member relation predicate
         * @return this builder
         */
        public Builder memberRelation(final Node memberRelation) {
            this.memberRelation = memberRelation;
            return this;
        }

        /**
         * Set the membership resource value.
         * @param membershipResource the member resource identifier
         * @return this builder
         */
        public Builder membershipResource(final Node membershipResource) {
            this.membershipResource = membershipResource;
            return this;
        }

        /**
         * Set the member of relation value.
         * @param memberOfRelation the member of relation predicate
         * @return this builder
         */
        public Builder memberOfRelation(final Node memberOfRelation) {
            this.memberOfRelation = memberOfRelation;
            return this;
        }

        /**
         * Set the inserted content relation value.
         * @param insertedContentRelation the inserted content relation predicate
         * @return this builder
         */
        public Builder insertedContentRelation(final Node insertedContentRelation) {
            this.insertedContentRelation = insertedContentRelation;
            return this;
        }

        /**
         * Set the agent value.
         * @param agent the agent associated with the operation
         * @return this builder
         */
        public Builder agent(final Node agent) {
            this.agent = agent;
            return this;
        }

        /**
         * Set the binary metadata.
         * @param binary the binary metadata
         * @return this builder
         */
        public Builder binary(final BinaryMetadata binary) {
            this.binary = binary;
            return this;
        }

        /**
         * Set any metadata graph names.
         * @param graphNames the metadata graph names
         * @return this builder
         */
        public Builder metadataGraphNames(final Set<Node> graphNames) {
            this.graphNames = requireNonNull(graphNames, "Metadata graph names may not be null!");
            return this;
        }

        /**
         * Set a revision value for the resource.
         * @param revision the revision value
         * @return this builder
         */
        public Builder revision(final String revision) {
            this.revision = revision;
            return this;
        }

        /**
         * Set a property on the resource metadata.
         * @param key the property key
         * @param value the property value
         * @return this builder
         */
        public Builder property(final String key, final String value) {
            this.properties.put(key, value);
            return this;
        }

        /**
         * Set the links that clients manage for this resource.
         * @param linkset a linkset, serialized as {@code application/linkset+json}, may be {@code null}
         * @return this builder
         */
        public Builder linkset(final String linkset) {
            this.linkset = linkset;
            return this;
        }

        /**
         * Build the Metadata object, transitioning this builder to the built state.
         * @return the built Metadata
         */
        public Metadata build() {
            return new Metadata(identifier, ixnModel, container, membershipResource, memberRelation, memberOfRelation,
                            insertedContentRelation, agent, binary, revision, graphNames, unmodifiableMap(properties),
                            linkset);
        }
    }
}

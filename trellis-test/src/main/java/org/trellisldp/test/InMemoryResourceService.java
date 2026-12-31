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
package org.trellisldp.test;

import static java.time.Instant.now;
import static java.util.Collections.emptySet;
import static java.util.Comparator.comparing;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.vocabulary.LDP.PreferContainment;
import static org.trellisldp.vocabulary.LDP.contains;
import static org.trellisldp.vocabulary.Trellis.PreferUserManaged;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.Linkset;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.TrellisUtils;
import org.trellisldp.vocabulary.LDP;

/**
 * A {@link ResourceService} that stores its contents in memory, for testing.
 */
public class InMemoryResourceService implements ResourceService {

    private static final Logger LOG = LoggerFactory.getLogger(InMemoryResourceService.class);

    private static final AtomicLong serviceCounter = new AtomicLong();

    private final long serviceNumber = serviceCounter.getAndIncrement();

    private final String idPrefix = getClass().getSimpleName() + "-" + serviceNumber + ":";

    private final AtomicLong idCounter = new AtomicLong();

    private final Map<Node, InMemoryResource> resources = new ConcurrentHashMap<>();

    private final Map<Node, Set<Node>> containment = new ConcurrentHashMap<>();

    private final Map<Node, DatasetGraph> auditData = new ConcurrentHashMap<>();

    private static final Set<Node> SUPPORTED_IXN_MODELS = Set.of(LDP.RDFSource, LDP.NonRDFSource,
            LDP.Container, LDP.BasicContainer);

    @Override
    public Resource get(final Node identifier) {
        final Node normalized = TrellisUtils.normalizeIdentifier(identifier);
        if (resources.containsKey(normalized)) {
            LOG.debug("Retrieving resource: {}", normalized);
            final Resource resource = resources.get(normalized);
            getAudit(normalized).stream().peek(q -> LOG.debug("Retrieved audit tuple: {}", q))
                .forEach(resource.dataset()::add);
            final Set<Node> contained = containment.getOrDefault(normalized, emptySet());
            contained.stream().map(c -> containmentQuad(c, identifier)).forEach(resource.dataset()::add);
            return resource;
        }
        LOG.debug("Resource: {} not found.", normalized);
        return MISSING_RESOURCE;
    }

    private static Quad containmentQuad(final Node container, final Node identifier) {
        final Node c = identifier.getURI().endsWith("/")
            ? identifier : createURI(identifier.getURI() + "/");
        return Quad.create(PreferContainment, c, contains, container);
    }

    @Override
    public void replace(final Metadata metadata, final DatasetGraph data) {
        final Node identifier = TrellisUtils.normalizeIdentifier(metadata.getIdentifier());
        final Node ixnModel = metadata.getInteractionModel();
        final Node container = metadata.getContainer().map(TrellisUtils::normalizeIdentifier).orElse(null);
        final BinaryMetadata binary = metadata.getBinary().orElse(null);
        final InMemoryResource newResource = new InMemoryResource(identifier, ixnModel, container, now(), data, binary,
                metadata.getLinkset().orElse(null));
        resources.put(identifier, newResource);
        metadata.getContainer().map(this::getContained).ifPresent(contained -> contained.add(identifier));
    }

    @Override
    public void delete(final Metadata metadata) {
        final Node identifier = TrellisUtils.normalizeIdentifier(metadata.getIdentifier());
        resources.remove(identifier);
        metadata.getContainer().map(this::getContained).ifPresent(contained -> contained.remove(identifier));
    }

    private Set<Node> getContained(final Node container) {
        return containment.computeIfAbsent(container, dummy -> concurrentHashSet());
    }

    private DatasetGraph getAudit(final Node identifier) {
        return auditData.computeIfAbsent(identifier, dummy -> DatasetGraphFactory.create());
    }

    private static <T> Set<T> concurrentHashSet() {
        return ConcurrentHashMap.newKeySet();
    }

    @Override
    public void add(final Node identifier, final DatasetGraph newData) {
        newData.stream().peek(q -> LOG.debug("Received audit tuple: {}", q))
            .forEach(getAudit(TrellisUtils.normalizeIdentifier(identifier))::add);
    }

    @Override
    public void touch(final Node identifier) {
        resources.get(TrellisUtils.normalizeIdentifier(identifier)).modified = now();
    }

    @Override
    public List<ContainerMember> getMembers(final Node identifier, final Node after, final int limit) {
        return containment.getOrDefault(TrellisUtils.normalizeIdentifier(identifier), emptySet()).stream()
            .filter(member -> after == null || member.getURI().compareTo(after.getURI()) > 0)
            .sorted(comparing(Node::getURI)).limit(limit).map(resources::get)
            .map(res -> new ContainerMember(res.getIdentifier(), res.getInteractionModel(), res.getModified(),
                        res.getBinaryMetadata())).toList();
    }

    @Override
    public long countMembers(final Node identifier) {
        return containment.getOrDefault(TrellisUtils.normalizeIdentifier(identifier), emptySet()).size();
    }

    @Override
    public List<Triple> getProperties(final Collection<Node> identifiers, final Collection<Node> predicates) {
        return identifiers.stream().filter(resources::containsKey)
            .flatMap(id -> resources.get(id).dataset().getGraph(PreferUserManaged).stream()
                    .filter(triple -> id.equals(triple.getSubject())))
            .filter(triple -> predicates.contains(triple.getPredicate())).toList();
    }

    @Override
    public Set<Node> supportedInteractionModels() {
        return SUPPORTED_IXN_MODELS;
    }

    @Override
    public String generateIdentifier() {
        return idPrefix + idCounter.getAndIncrement();
    }

    private static final class InMemoryResource implements Resource {

        private final Node identifier;

        private final Node ixnModel;

        private final Node container;

        private Instant modified;

        private final DatasetGraph dataset;

        private final BinaryMetadata binaryMetadata;

        private final Linkset linkset;

        private InMemoryResource(final Node identifier, final Node ixnModel, final Node container,
                        final Instant modified, final DatasetGraph dataset, final BinaryMetadata binaryMetadata,
                        final Linkset linkset) {
            this.identifier = identifier;
            this.ixnModel = ixnModel;
            this.container = container;
            this.modified = modified;
            this.dataset = dataset;
            this.binaryMetadata = binaryMetadata;
            this.linkset = linkset;
        }

        @Override
        public Optional<Linkset> getLinkset() {
            return Optional.ofNullable(linkset);
        }

        @Override
        public Optional<BinaryMetadata> getBinaryMetadata() {
            return Optional.ofNullable(binaryMetadata);
        }

        @Override
        public Node getIdentifier() {
            return identifier;
        }

        @Override
        public Node getInteractionModel() {
            return ixnModel;
        }

        @Override
        public Instant getModified() {
            return modified;
        }

        @Override
        public Optional<Node> getContainer() {
            return Optional.ofNullable(container);
        }

        @SuppressWarnings("unchecked")
        @Override
        public Stream<Quad> stream() {
            return (Stream<Quad>) dataset.stream();
        }

        @Override
        public DatasetGraph dataset() {
            return dataset;
        }
    }
}

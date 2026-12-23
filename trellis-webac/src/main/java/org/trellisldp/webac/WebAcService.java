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
package org.trellisldp.webac;

import static java.util.Collections.emptySet;
import static java.util.Collections.unmodifiableList;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toSet;
import static org.apache.jena.rdf.model.ModelFactory.createDefaultModel;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.api.TrellisUtils.getContainer;
import static org.trellisldp.api.TrellisUtils.toGraph;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RiotException;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.apache.jena.vocabulary.VCARD4;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.api.TrellisUtils;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.Trellis;

/**
 * A WebAc implementation, based on the rules defined by SOLID.
 *
 * @see <a href="https://github.com/solid/web-access-control-spec">SOLID Web Access Control</a>
 *
 * @author acoburn
 */

@ApplicationScoped
public class WebAcService {

    /** The configuration key controlling whether to check member resources at the AuthZ enforcement point. */
    public static final String CONFIG_WEBAC_MEMBERSHIP_CHECK = "trellis.webac.membership-check";
    /** The configuration key controlling the classpath location of the default root acl. */
    public static final String CONFIG_WEBAC_DEFAULT_ACL_LOCATION = "trellis.webac.default-acl-location";
    /** The configuration key controlling whether the root ACL is initialized. */
    public static final String CONFIG_WEBAC_INITIALIZE_ROOT_ACL = "trellis.webac.initialize-root-acl";
    /** The default classpath location of the default root acl. */
    public static final String DEFAULT_ACL_LOCATION = "org/trellisldp/webac/defaultAcl.ttl";

    private static final Logger LOGGER = getLogger(WebAcService.class);
    private static final Node root = createIRI(TRELLIS_DATA_PREFIX);
    private static final Node rootAuth = createIRI(TRELLIS_DATA_PREFIX + "#auth");
    private static final Set<Node> allModes = new HashSet<>();


    static {
        allModes.add(ACL.Read);
        allModes.add(ACL.Write);
        allModes.add(ACL.Control);
        allModes.add(ACL.Append);
    }

    private List<Authorization> defaultRootAuthorizations;

    @Inject
    @ConfigProperty(name = CONFIG_WEBAC_MEMBERSHIP_CHECK,
                    defaultValue = "false")
    boolean checkMembershipResources;

    @Inject
    @ConfigProperty(name = CONFIG_WEBAC_INITIALIZE_ROOT_ACL,
                    defaultValue = "true")
    boolean initializeRoot;

    @Inject
    @ConfigProperty(name = CONFIG_WEBAC_DEFAULT_ACL_LOCATION,
                    defaultValue = DEFAULT_ACL_LOCATION)
    String defaultAuthResourceLocation;

    @Inject
    ResourceService resourceService;

    /**
     * Initializes the root ACL, if there is no root ACL.
     */
    @PostConstruct
    public void initialize() {
        defaultRootAuthorizations = unmodifiableList(getDefaultRootAuthorizations(defaultAuthResourceLocation));
        if (initializeRoot) {
            final DatasetGraph dataset = generateDefaultRootAuthorizationsDataset(defaultAuthResourceLocation);
            try {
                initialize(this.resourceService.get(root), dataset);
            } catch (final RuntimeException err) {
                LOGGER.warn("Unable to auto-initialize Trellis: {}. See DEBUG log for more info", err.getMessage());
                LOGGER.debug("Error auto-initializing Trellis", err);
            } finally {
                dataset.close();
            }
        }
    }

    private void initialize(final Resource res, final DatasetGraph dataset) {
        if (!res.hasMetadata(Trellis.PreferAccessControl)) {
            LOGGER.info("Initializing root ACL: {}", res.getIdentifier());
            try (final Stream<Quad> quads = res.stream(Trellis.PreferUserManaged)) {
                quads.forEach(dataset::add);
            }
            final Set<Node> metadata = new HashSet<>(res.getMetadataGraphNames());
            metadata.add(Trellis.PreferAccessControl);
            this.resourceService.replace(Metadata.builder(res).metadataGraphNames(metadata).build(), dataset);
        } else {
            LOGGER.info("Root ACL is present, not initializing: {}", res.getIdentifier());
        }
    }

    /**
     * Get the allowable access modes for the given session to the specified resource.
     * @param identifier the resource identifier
     * @param session the agent's session
     * @return a set of allowable access modes
     */
    public Set<Node> getAccessModes(final Node identifier, final Session session) {
        return getAuthorizedModes(identifier, session).accessModes();
    }

    /**
     * Get the authorized modes for the resources.
     * @param identifier the resource identifier
     * @param session the agent's session
     * @return the authorized modes
     */
    public AuthorizedModes getAuthorizedModes(final Node identifier, final Session session) {
        requireNonNull(session, "A non-null session must be provided!");

        if (Trellis.AdministratorAgent.equals(session.getAgent())) {
            return new AuthorizedModes(null, allModes);
        }

        LOGGER.debug("Looking up ACL for agent [{}] on resource [{}]", session.getAgent(), identifier);
        final AuthorizedModes authorizedModes = getAuthz(identifier, session.getAgent());
        return session.getDelegatedBy().map(delegate -> {
                final Set<Node> modes = new HashSet<>(authorizedModes.accessModes());
                modes.retainAll(getAuthz(identifier, delegate).accessModes());
                return new AuthorizedModes(authorizedModes.effectiveAcl(), modes);
            }).orElse(authorizedModes);
    }

    private AuthorizedModes getAuthz(final Node identifier, final Node agent) {
        final AuthorizedModes authModes = getModesFor(identifier, agent);

        if (authModes.accessModes().isEmpty()) {
            LOGGER.debug("Agent [{}] has no access to resource [{}]", agent, identifier);
        }
        final Set<Node> modes = new HashSet<>(authModes.accessModes());
        // consider membership resources, if relevant
        if (checkMembershipResources && hasWritableMode(modes)) {
            getContainer(identifier).map(resourceService::get).flatMap(Resource::getMembershipResource)
                .map(TrellisUtils::normalizeIdentifier).map(member -> getModesFor(member, agent))
                .ifPresent(memberModes -> {
                    if (!memberModes.accessModes().contains(ACL.Write)) {
                        modes.remove(ACL.Write);
                    }
                    if (!memberModes.accessModes().contains(ACL.Append)) {
                        modes.remove(ACL.Append);
                    }
                });
            return new AuthorizedModes(authModes.effectiveAcl(), modes);
        }
        return authModes;
    }

    private AuthorizedModes getModesFor(final Node identifier, final Node agent) {
        return getNearestResource(identifier).map(resource -> {
            final Authorizations authorizations = getAllAuthorizationsFor(resource,
                    !identifier.equals(resource.getIdentifier()));
            return new AuthorizedModes(authorizations.getIdentifier(), authorizations.stream()
                    .filter(agentFilter(agent)).flatMap(auth -> auth.getMode().stream()).collect(toSet()));
        }).orElseGet(() -> new AuthorizedModes(root, emptySet()));
    }

    private Optional<Resource> getNearestResource(final Node identifier) {
        final Resource res = resourceService.get(identifier);
        if (resourceExists(res)) {
            return Optional.of(res);
        }
        return getContainer(identifier).flatMap(this::getNearestResource);
    }

    private Predicate<Authorization> agentFilter(final Node agent) {
        return auth -> auth.getAgentClass().contains(FOAF.Agent.asNode()) ||
            (auth.getAgentClass().contains(ACL.AuthenticatedAgent) && !Trellis.AnonymousAgent.equals(agent)) ||
            auth.getAgent().contains(agent) || auth.getAgentGroup().stream().anyMatch(isAgentInGroup(agent));
    }

    private Predicate<Node> isAgentInGroup(final Node agent) {
        return group -> {
            final Resource res = resourceService.get(TrellisUtils.normalizeIdentifier(group));
            try (final Stream<Node> triples = res.stream(Trellis.PreferUserManaged)
                    .filter(t -> t.getSubject().equals(group) && t.getPredicate().equals(VCARD4.hasMember.asNode()))
                    .map(Quad::getObject)) {
                return triples.anyMatch(agent::equals);
            }
        };
    }

    private Authorizations getAllAuthorizationsFor(final Resource resource, final boolean inherited) {
        LOGGER.debug("Checking ACL for: {}", resource.getIdentifier());
        if (resource.hasMetadata(Trellis.PreferAccessControl)) {
            try {
                final Graph graph = resource.stream(Trellis.PreferAccessControl).map(Quad::asTriple)
                        .collect(toGraph());
                // Get the relevant Authorizations in the ACL resource
                final List<Authorization> authorizations = getAuthorizationFromGraph(resource.getIdentifier(), graph);
                // Check for any acl:default statements if checking for inheritance
                if (inherited) {
                    return new Authorizations(resource.getIdentifier(),
                            authorizations.stream().filter(getInheritedAuth(resource.getIdentifier())));
                }
                // If not inheriting, just return the relevant Authorizations
                return new Authorizations(resource.getIdentifier(), authorizations.stream()
                        .filter(auth -> auth.getAccessTo().contains(resource.getIdentifier())));
            } catch (final RuntimeException ex) {
                throw new TrellisRuntimeException("Error reading access control graph", ex);
            }
        } else if (root.equals(resource.getIdentifier())) {
            return new Authorizations(root, defaultRootAuthorizations.stream());
        }
        // Nothing here, check the parent
        LOGGER.debug("No ACL for {}; looking up parent resource", resource.getIdentifier());
        return getContainer(resource.getIdentifier()).flatMap(this::getNearestResource)
            .map(res -> getAllAuthorizationsFor(res, true)).orElseGet(() -> new Authorizations(root));
    }

    static List<Authorization> getAuthorizationFromGraph(final Node identifier, final Graph graph) {
        try {
            return graph.stream().map(Triple::getSubject).distinct()
                .map(subject -> Authorization.from(subject, graph.stream(subject, null, null).collect(toGraph())))
                .filter(auth -> auth.getAccessTo().contains(identifier) || auth.getDefault().contains(identifier))
                .toList();
        } catch (final RuntimeException ex) {
            throw new TrellisRuntimeException("Error reading access control graph", ex);
        }
    }

    static class Authorizations {
        private final Node resource;
        private final Stream<Authorization> stream;

        public Authorizations(final Node resource) {
            this(resource, Stream.empty());
        }

        public Authorizations(final Node resource, final Stream<Authorization> stream) {
            this.resource = resource;
            this.stream = stream;
        }

        public Node getIdentifier() {
            return resource;
        }

        public Stream<Authorization> stream() {
            return stream;
        }
    }

    static boolean hasWritableMode(final Set<Node> modes) {
        return modes.contains(ACL.Write) || modes.contains(ACL.Append);
    }

    static boolean resourceExists(final Resource res) {
        return !MISSING_RESOURCE.equals(res) && !DELETED_RESOURCE.equals(res);
    }

    static Predicate<Authorization> getInheritedAuth(final Node identifier) {
        return auth -> root.equals(identifier) || auth.getDefault().contains(identifier);
    }

    static List<Authorization> getDefaultRootAuthorizations(final String resource) {
        return List.of(Authorization.from(rootAuth,
                    generateDefaultRootAuthorizationsDataset(resource).getGraph(Trellis.PreferAccessControl)));
    }

    static DatasetGraph generateDefaultRootAuthorizationsDataset(final String resource) {
        final DatasetGraph dataset = DatasetGraphFactory.create();
        final Model model = createDefaultModel();
        try (final InputStream is = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (is != null) {
                LOGGER.debug("Using classpath resource for default root ACL: {}", resource);
                RDFParser.source(is).lang(TURTLE).base(TRELLIS_DATA_PREFIX).parse(model);
            } else {
                LOGGER.debug("Using external resource for default root ACL: {}", resource);
                RDFParser.source(resource).lang(TURTLE).base(TRELLIS_DATA_PREFIX).parse(model);
            }
            model.getGraph().stream().map(triple -> Quad.create(Trellis.PreferAccessControl,
                        triple.getSubject(), triple.getPredicate(), triple.getObject())).forEach(dataset::add);
        } catch (final IOException | RiotException ex) {
            LOGGER.warn("Couldn't initialize root ACL with {}, falling back to default: {}", resource, ex.getMessage());
        } finally {
            model.close();
        }

        // Fallback to manual creation
        if (dataset.isEmpty()) {
            dataset.add(Quad.create(Trellis.PreferAccessControl, rootAuth, ACL.mode, ACL.Read));
            dataset.add(Quad.create(Trellis.PreferAccessControl, rootAuth, ACL.mode, ACL.Write));
            dataset.add(Quad.create(Trellis.PreferAccessControl, rootAuth, ACL.mode, ACL.Control));
            dataset.add(Quad.create(Trellis.PreferAccessControl, rootAuth, ACL.mode, ACL.Append));
            dataset.add(Quad.create(Trellis.PreferAccessControl, rootAuth, ACL.agentClass, FOAF.Agent.asNode()));
            dataset.add(Quad.create(Trellis.PreferAccessControl, rootAuth, ACL.default_, root));
            dataset.add(Quad.create(Trellis.PreferAccessControl, rootAuth, ACL.accessTo, root));
        }
        return dataset;
    }
}

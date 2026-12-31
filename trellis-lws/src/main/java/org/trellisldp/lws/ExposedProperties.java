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

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Startup;
import jakarta.inject.Inject;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.util.NodeCmp;
import org.eclipse.microprofile.config.Config;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.DC;

/**
 * Reads the properties of the members of a container that are included in its listing.
 *
 * <p>The server sets the list of properties. Anyone who can read a container can see the values for all of its members.
 */
@ApplicationScoped
public class ExposedProperties {

    /**
     * The configuration key for the properties of members in a container listing: a comma-separated list of IRIs. The
     * default is {@code dcterms:title}. With an empty value, there are no such properties.
     */
    public static final String CONFIG_LWS_EXPOSED_PROPERTIES = "trellis.lws.exposed-properties";

    /** The configuration key for the maximum number of characters in a value, 1000 by default. */
    public static final String CONFIG_LWS_EXPOSED_PROPERTIES_MAX_LENGTH = "trellis.lws.exposed-properties.max-length";

    static final int DEFAULT_MAX_LENGTH = 1000;

    private static final Comparator<Triple> ORDER = Comparator
        .comparing(Triple::getPredicate, NodeCmp::compareRDFTerms)
        .thenComparing(Triple::getObject, NodeCmp::compareRDFTerms);

    /**
     * A property of a member.
     *
     * @param predicate the predicate
     * @param value the value, which is a literal or an IRI
     */
    record Property(Node predicate, Node value) {
    }

    @Inject
    ResourceService resourceService;

    private final List<Node> predicates;
    private final int maxLength;

    /**
     * Read the list of properties and the maximum length from the configuration.
     *
     * @throws IllegalArgumentException if a property is not an absolute IRI or the maximum length is invalid
     */
    public ExposedProperties() {
        this(getConfig());
    }

    ExposedProperties(final Config config) {
        this(getNames(config), config.getOptionalValue(CONFIG_LWS_EXPOSED_PROPERTIES_MAX_LENGTH, Integer.class)
                .orElse(DEFAULT_MAX_LENGTH));
    }

    ExposedProperties(final List<String> names, final int maxLength) {
        if (maxLength < 1) {
            throw new IllegalArgumentException("Invalid value in " + CONFIG_LWS_EXPOSED_PROPERTIES_MAX_LENGTH + ": "
                    + maxLength);
        }
        this.maxLength = maxLength;
        this.predicates = names.stream().map(ExposedProperties::toPredicate).distinct().toList();
    }

    /**
     * Create this bean at startup, so that an invalid setting stops the application.
     *
     * @param event the startup event
     */
    void onStartup(@Observes final Startup event) {
        // The constructor checks the configuration
    }

    /**
     * Get the names of the properties.
     *
     * @return the IRIs
     */
    List<String> getNames() {
        return predicates.stream().map(Node::getURI).toList();
    }

    /**
     * Read the properties of some members.
     *
     * @param members the members
     * @param baseUrl the base URL of the server
     * @return the properties of each member that has any, by the identifier of the member. The order is always the
     *     same, so that the same listing has the same content
     */
    Map<Node, List<Property>> read(final List<ContainerMember> members, final String baseUrl) {
        if (predicates.isEmpty() || members.isEmpty()) {
            return Map.of();
        }
        // A blank node is left out, because its own properties are not in the listing. A long value is left out and not
        // cut short, because the listing would then have a value that the client did not write.
        final List<Node> identifiers = members.stream().map(ContainerMember::identifier).toList();
        return resourceService.getProperties(identifiers, predicates).stream()
            .filter(triple -> isExposed(resourceService.unskolemize(triple.getObject())))
            .sorted(ORDER)
            .collect(groupingBy(Triple::getSubject, mapping(triple -> new Property(triple.getPredicate(),
                            resourceService.toExternal(triple.getObject(), baseUrl)), toList())));
    }

    private boolean isExposed(final Node value) {
        return value.isLiteral() ? value.getLiteralLexicalForm().length() <= maxLength
            : value.isURI() && value.getURI().length() <= maxLength;
    }

    private static List<String> getNames(final Config config) {
        // An optional value does not show the difference between an empty setting and a missing one
        final String value = config.getConfigValue(CONFIG_LWS_EXPOSED_PROPERTIES).getValue();
        return value == null ? List.of(DC.title.getURI())
            : Stream.of(value.split(",")).map(String::strip).filter(name -> !name.isEmpty()).toList();
    }

    private static Node toPredicate(final String name) {
        try {
            if (URI.create(name).isAbsolute()) {
                return NodeFactory.createURI(name);
            }
        } catch (final IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid IRI in " + CONFIG_LWS_EXPOSED_PROPERTIES + ": " + name, ex);
        }
        throw new IllegalArgumentException("Not an absolute IRI in " + CONFIG_LWS_EXPOSED_PROPERTIES + ": " + name);
    }
}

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
package org.trellisldp.triplestore;

import static java.time.Instant.now;
import static java.util.stream.Collectors.toSet;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.trellisldp.triplestore.TriplestoreUtils.getString;
import static org.trellisldp.triplestore.TriplestoreUtils.literal;
import static org.trellisldp.triplestore.TriplestoreUtils.select;
import static org.trellisldp.triplestore.TriplestoreUtils.toIRI;
import static org.trellisldp.triplestore.TriplestoreUtils.update;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.apache.jena.vocabulary.RDF;
import org.trellisldp.api.AccessAction;
import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.AccessTarget;
import org.trellisldp.api.GrantPermission;
import org.trellisldp.api.StorageConflictException;

/**
 * A service that stores access grants in a triplestore.
 *
 * <p>Each grant has a named graph with its document and its permissions. The graph {@code trellis:AccessGrants} lists
 * the grants. Clients can put any triples in the graphs of their own resources, but not in that one, so a permission
 * only counts if its graph is listed there.
 *
 * <p>A triplestore runs each update in one transaction, so the conditions are part of the updates. An update doesn't
 * report whether it changed anything, so a new grant is read afterwards.
 */
@ApplicationScoped
public class TriplestoreAccessService implements AccessService {

    private static final String PREFIXES = """
        PREFIX dc: <http://purl.org/dc/terms/>
        PREFIX trellis: <http://www.trellisldp.org/ns/trellis#>
        """;

    // The storage needs a pattern of its own, because a path of length zero also matches a resource that doesn't exist
    private static final String CREATE = PREFIXES + """
        INSERT {
            GRAPH trellis:AccessGrants { ?grant trellis:storage ?storage ; dc:created ?created }
            GRAPH ?grant {
                ?grant trellis:content ?content .
                %s
            }
        }
        WHERE { GRAPH trellis:PreferServerManaged {
            ?storage a ?type .
            %s
        } }""";

    private static final String GET = PREFIXES + """
        SELECT ?content ?created
        WHERE {
            GRAPH trellis:AccessGrants {
                ?grant trellis:storage ?storage ; dc:created ?created
                FILTER NOT EXISTS { ?grant trellis:revoked ?date }
            }
            GRAPH ?grant { ?grant trellis:content ?content }
        }""";

    private static final String REVOKE = PREFIXES + """
        INSERT { GRAPH trellis:AccessGrants { ?grant trellis:revoked ?now } }
        WHERE { GRAPH trellis:AccessGrants {
            ?grant trellis:storage ?storage
            FILTER NOT EXISTS { ?grant trellis:revoked ?date }
        } }""";

    private static final String PERMISSIONS = PREFIXES + """
        SELECT DISTINCT ?permission ?actions ?constraints
        WHERE {
            {
                GRAPH trellis:PreferServerManaged { ?resource dc:isPartOf* ?container }
                GRAPH ?grant { ?permission trellis:collection ?container }
            } UNION {
                GRAPH ?grant { ?permission trellis:target ?resource }
            }
            GRAPH ?grant {
                ?permission trellis:assignee ?assignee ; trellis:actions ?actions ; trellis:constraints ?constraints
            }
            FILTER (?assignee IN (?agent, ?everyone))
            GRAPH trellis:AccessGrants {
                ?grant trellis:storage ?storage
                FILTER NOT EXISTS { ?grant trellis:revoked ?date }
            }
            FILTER NOT EXISTS {
                GRAPH trellis:PreferServerManaged { ?resource dc:type trellis:DeletedResource }
            }
        }""";

    private static final String SEPARATOR = " ";

    @Inject
    RDFConnection rdfConnection;

    @Override
    public void createGrant(final AccessDocument grant, final List<GrantPermission> permissions) {
        final Node graph = toIRI(grant.identifier());
        final Map<String, Node> values = new HashMap<>(Map.of("grant", graph, "storage", grant.storage(),
                    "created", literal(grant.created()), "content", createLiteralDT(grant.content(), RDF.dtRDFJSON)));
        final Map<Node, String> targets = new HashMap<>();
        final StringBuilder triples = new StringBuilder();
        for (int i = 0; i < permissions.size(); i++) {
            final GrantPermission permission = permissions.get(i);
            values.put("permission" + i, createURI(graph.getURI() + "#permission" + i));
            values.put("assignee" + i, permission.assignee());
            values.put("actions" + i, literal(String.join(SEPARATOR,
                            permission.permission().actions().stream().map(AccessAction::name).toList())));
            values.put("constraints" + i, createLiteralDT(
                        AccessConstraint.toJson(permission.permission().constraints()), RDF.dtRDFJSON));
            triples.append("""
                    ?permission%1$d trellis:assignee ?assignee%1$d ; trellis:actions ?actions%1$d ;
                        trellis:constraints ?constraints%1$d .
                    """.formatted(i));
            for (final AccessTarget target : permission.targets()) {
                final String name = targets.computeIfAbsent(target.resource(), resource -> "target" + targets.size());
                triples.append("?permission%d trellis:%s ?%s .\n".formatted(i,
                            target.collection() ? "collection" : "target", name));
            }
        }
        final StringBuilder conditions = new StringBuilder();
        targets.forEach((resource, name) -> {
            values.put(name, resource);
            conditions.append("?%s dc:isPartOf* ?storage .\n".formatted(name));
        });
        update(rdfConnection, CREATE.formatted(triples, conditions), values);
        if (getGrant(grant.storage(), grant.identifier()).isEmpty()) {
            throw new StorageConflictException("A target of an access grant is not in the storage " + grant.storage());
        }
    }

    @Override
    public Optional<AccessDocument> getGrant(final Node storage, final UUID identifier) {
        final List<AccessDocument> grants = new ArrayList<>();
        select(rdfConnection, GET, Map.of("grant", toIRI(identifier), "storage", storage), qs ->
                grants.add(new AccessDocument(identifier, storage, getString(qs, "content"),
                        Instant.parse(getString(qs, "created")))));
        return grants.stream().findFirst();
    }

    @Override
    public void revokeGrant(final Node storage, final UUID identifier) {
        update(rdfConnection, REVOKE, Map.of("grant", toIRI(identifier), "storage", storage, "now", literal(now())));
    }

    @Override
    public List<AccessPermission> getPermissions(final Node resource, final Node agent) {
        final List<AccessPermission> permissions = new ArrayList<>();
        select(rdfConnection, PERMISSIONS, Map.of("resource", resource, "agent", agent,
                    "everyone", FOAF.Agent.asNode()), qs -> permissions.add(new AccessPermission(
                            Stream.of(getString(qs, "actions").split(SEPARATOR)).map(AccessAction::valueOf)
                                .collect(toSet()),
                            AccessConstraint.fromJson(getString(qs, "constraints")))));
        return permissions;
    }
}

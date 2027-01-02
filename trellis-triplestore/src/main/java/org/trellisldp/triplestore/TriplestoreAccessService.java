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
import static org.trellisldp.triplestore.TriplestoreUtils.toUUID;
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
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.apache.jena.vocabulary.RDF;
import org.trellisldp.api.AccessAction;
import org.trellisldp.api.AccessClients;
import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessFilter;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.AccessTarget;
import org.trellisldp.api.AccessViewer;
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
        SELECT DISTINCT ?content ?created
        WHERE {
            %s
            GRAPH trellis:AccessGrants { ?grant dc:created ?created }
            GRAPH ?grant { ?grant trellis:content ?content }
        }""";

    // The page is found first, so that only its own documents are read
    private static final String LIST = PREFIXES + """
        SELECT ?grant ?content ?created
        WHERE {
            {
                SELECT DISTINCT ?grant
                WHERE {
                    %s
                }
                ORDER BY STR(?grant)
                LIMIT %d
            }
            GRAPH trellis:AccessGrants { ?grant dc:created ?created }
            GRAPH ?grant { ?grant trellis:content ?content }
        }
        ORDER BY STR(?grant)""";

    private static final String COUNT = PREFIXES + """
        SELECT (COUNT(DISTINCT ?grant) AS ?count)
        WHERE {
            %s
        }""";

    private static final String ACTIVE = """
        GRAPH trellis:AccessGrants {
            ?grant trellis:storage ?storage
            FILTER NOT EXISTS { ?grant trellis:revoked ?date }
        }
        """;

    private static final String VISIBLE = """
        GRAPH ?grant {
            ?visible trellis:assignee ?viewer .
            { ?visible trellis:client ?client } UNION {
                ?visible trellis:clientsExcluded true
                FILTER NOT EXISTS { ?visible trellis:excludedClient ?client }
            }
        }
        """;

    private static final String VISIBLE_WITHOUT_CLIENT = """
        GRAPH ?grant {
            ?visible trellis:assignee ?viewer ; trellis:clientsExcluded true
            FILTER NOT EXISTS { ?visible trellis:excludedClient ?anyClient }
        }
        """;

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
    private static final String GRANT = "grant";
    private static final String TARGET = "target";

    @Inject
    RDFConnection rdfConnection;

    @Override
    public void createGrant(final AccessDocument grant, final List<GrantPermission> permissions) {
        final Node graph = toIRI(grant.identifier());
        final Map<String, Node> values = new HashMap<>(Map.of(GRANT, graph, "storage", grant.storage(),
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
            final AccessClients clients = AccessClients.of(permission.permission().constraints());
            triples.append("?permission%d trellis:clientsExcluded %s .\n".formatted(i, clients.excluded()));
            for (final String client : clients.values()) {
                final String name = "client" + i + "_" + values.size();
                values.put(name, literal(client));
                triples.append("?permission%d trellis:%s ?%s .\n".formatted(i,
                            clients.excluded() ? "excludedClient" : "client", name));
            }
            triples.append("""
                    ?permission%1$d trellis:assignee ?assignee%1$d ; trellis:actions ?actions%1$d ;
                        trellis:constraints ?constraints%1$d .
                    """.formatted(i));
            for (final AccessTarget target : permission.targets()) {
                final String name = targets.computeIfAbsent(target.resource(), resource -> TARGET + targets.size());
                triples.append("?permission%d trellis:%s ?%s .\n".formatted(i,
                            target.collection() ? "collection" : TARGET, name));
            }
        }
        final StringBuilder conditions = new StringBuilder();
        targets.forEach((resource, name) -> {
            values.put(name, resource);
            conditions.append("?%s dc:isPartOf* ?storage .\n".formatted(name));
        });
        update(rdfConnection, CREATE.formatted(triples, conditions), values);
        if (getGrant(grant.storage(), grant.identifier(), null).isEmpty()) {
            throw new StorageConflictException("A target of an access grant is not in the storage " + grant.storage());
        }
    }

    @Override
    public Optional<AccessDocument> getGrant(final Node storage, final UUID identifier, final AccessViewer viewer) {
        final Map<String, Node> values = new HashMap<>(Map.of(GRANT, toIRI(identifier)));
        final String query = GET.formatted(getPatterns(storage, viewer, AccessFilter.ALL, values));
        return list(query, values, qs -> toDocument(qs, identifier, storage)).stream().findFirst();
    }

    @Override
    public List<AccessDocument> getGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter,
            final UUID after, final int limit) {
        final Map<String, Node> values = new HashMap<>();
        String patterns = getPatterns(storage, viewer, filter, values);
        if (after != null) {
            values.put("after", literal(toIRI(after).getURI()));
            patterns += "FILTER (STR(?grant) > ?after)";
        }
        return list(LIST.formatted(patterns, limit), values, qs ->
                toDocument(qs, toUUID(qs.getResource(GRANT).asNode()), storage));
    }

    @Override
    public long countGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter) {
        final Map<String, Node> values = new HashMap<>();
        final String patterns = getPatterns(storage, viewer, filter, values);
        final AtomicLong count = new AtomicLong();
        select(rdfConnection, COUNT.formatted(patterns), values, qs -> count.set(qs.getLiteral("count").getLong()));
        return count.get();
    }

    @Override
    public void revokeGrant(final Node storage, final UUID identifier) {
        update(rdfConnection, REVOKE, Map.of(GRANT, toIRI(identifier), "storage", storage, "now", literal(now())));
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

    private List<AccessDocument> list(final String query, final Map<String, Node> values,
            final Function<QuerySolution, AccessDocument> mapper) {
        final List<AccessDocument> grants = new ArrayList<>();
        select(rdfConnection, query, values, qs -> grants.add(mapper.apply(qs)));
        return grants;
    }

    private static AccessDocument toDocument(final QuerySolution qs, final UUID identifier, final Node storage) {
        return new AccessDocument(identifier, storage, getString(qs, "content"),
                Instant.parse(getString(qs, "created")));
    }

    /*
     * Get the patterns that find the grants, and add the values of their variables. Those that match the fewest grants
     * are first, because the order matters to the query engine.
     */
    private static String getPatterns(final Node storage, final AccessViewer viewer, final AccessFilter filter,
            final Map<String, Node> values) {
        final StringBuilder patterns = new StringBuilder();
        if (!AccessFilter.ALL.equals(filter)) {
            patterns.append("GRAPH ?grant {\n");
            for (final AccessTarget target : filter.targets()) {
                final String name = TARGET + values.size();
                patterns.append("?match trellis:%s ?%s .\n".formatted(
                            target.collection() ? "collection" : TARGET, name));
                values.put(name, target.resource());
            }
            if (filter.assignee() != null) {
                patterns.append("?match trellis:assignee ?assignee .\n");
                values.put("assignee", filter.assignee());
            }
            patterns.append("?match trellis:actions ?actions .\n");
            filter.actions().forEach(action ->
                    patterns.append("FILTER (CONTAINS(?actions, \"%s\"))\n".formatted(action)));
            patterns.append("}\n");
        }
        if (viewer != null) {
            values.put("viewer", viewer.agent());
            if (viewer.client() == null) {
                patterns.append(VISIBLE_WITHOUT_CLIENT);
            } else {
                patterns.append(VISIBLE);
                values.put("client", literal(viewer.client()));
            }
        }
        values.put("storage", storage);
        return patterns.append(ACTIVE).toString();
    }
}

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
import org.trellisldp.vocabulary.Trellis;

/**
 * A service that stores access requests and access grants in a triplestore.
 *
 * <p>Each one has a named graph with its document and its permissions. The graphs {@code trellis:AccessRequests} and
 * {@code trellis:AccessGrants} list them. Clients can put any triples in the graphs of their own resources, but not in
 * those two, so a permission only counts if its graph is listed as a grant.
 *
 * <p>The targets of a request are strings, because they might not exist and anyone can choose them.
 *
 * <p>A triplestore runs each update in one transaction, so the conditions are part of the updates. An update doesn't
 * report whether it changed anything, so a new document is read afterwards.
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
            GRAPH ?list { ?document trellis:storage ?storage ; dc:created ?created }
            GRAPH ?document {
                ?document trellis:content ?content .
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
            GRAPH ?list { ?document dc:created ?created }
            GRAPH ?document { ?document trellis:content ?content }
        }""";

    // The page is found first, so that only its own documents are read
    private static final String LIST = PREFIXES + """
        SELECT ?document ?content ?created
        WHERE {
            {
                SELECT DISTINCT ?document
                WHERE {
                    %s
                }
                ORDER BY STR(?document)
                LIMIT %d
            }
            GRAPH ?list { ?document dc:created ?created }
            GRAPH ?document { ?document trellis:content ?content }
        }
        ORDER BY STR(?document)""";

    private static final String COUNT = PREFIXES + """
        SELECT (COUNT(DISTINCT ?document) AS ?count)
        WHERE {
            %s
        }""";

    private static final String ACTIVE = """
        GRAPH ?list {
            ?document trellis:storage ?storage
            FILTER NOT EXISTS { ?document trellis:revoked ?date }
        }
        """;

    private static final String VISIBLE = """
        GRAPH ?document {
            ?visible trellis:assignee ?viewer .
            { ?visible trellis:client ?client } UNION {
                ?visible trellis:clientsExcluded true
                FILTER NOT EXISTS { ?visible trellis:excludedClient ?client }
            }
        }
        """;

    private static final String VISIBLE_WITHOUT_CLIENT = """
        GRAPH ?document {
            ?visible trellis:assignee ?viewer ; trellis:clientsExcluded true
            FILTER NOT EXISTS { ?visible trellis:excludedClient ?anyClient }
        }
        """;

    private static final String VISIBLE_REQUEST = """
        GRAPH ?document { ?visible trellis:assignee ?viewer }
        """;

    private static final String DELETE_REQUEST = PREFIXES + """
        DELETE {
            GRAPH ?list { ?document ?property ?value }
            GRAPH ?document { ?subject ?predicate ?object }
        }
        WHERE {
            GRAPH ?list { ?document trellis:storage ?storage ; ?property ?value }
            GRAPH ?document { ?subject ?predicate ?object }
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

    private static final Node REQUESTS = createURI(Trellis.getNamespace() + "AccessRequests");
    private static final Node GRANTS = createURI(Trellis.getNamespace() + "AccessGrants");

    private static final String SEPARATOR = " ";
    private static final String DOCUMENT = "document";
    private static final String STORAGE = "storage";
    private static final String TARGET = "target";

    @Inject
    RDFConnection rdfConnection;

    @Override
    public void createRequest(final AccessDocument request, final List<GrantPermission> permissions) {
        final Map<String, Node> values = new HashMap<>();
        final StringBuilder triples = new StringBuilder();
        for (int i = 0; i < permissions.size(); i++) {
            addPermission(triples, values, REQUESTS, request, i, permissions.get(i));
        }
        create(REQUESTS, request, triples.toString(), "", values);
        if (getRequest(request.storage(), request.identifier(), null).isEmpty()) {
            throw new StorageConflictException("There is no storage at " + request.storage());
        }
    }

    @Override
    public Optional<AccessDocument> getRequest(final Node storage, final UUID identifier, final Node agent) {
        final Map<String, Node> values = new HashMap<>();
        return get(storage, identifier, getRequestPatterns(storage, agent, AccessFilter.ALL, values), values);
    }

    @Override
    public List<AccessDocument> getRequests(final Node storage, final Node agent, final AccessFilter filter,
            final UUID after, final int limit) {
        final Map<String, Node> values = new HashMap<>();
        return list(storage, getRequestPatterns(storage, agent, filter, values), values, after, limit);
    }

    @Override
    public long countRequests(final Node storage, final Node agent, final AccessFilter filter) {
        final Map<String, Node> values = new HashMap<>();
        return count(getRequestPatterns(storage, agent, filter, values), values);
    }

    @Override
    public void deleteRequest(final Node storage, final UUID identifier) {
        update(rdfConnection, DELETE_REQUEST, Map.of("list", REQUESTS, DOCUMENT, toIRI(identifier), STORAGE, storage));
    }

    @Override
    public void createGrant(final AccessDocument grant, final List<GrantPermission> permissions) {
        final Map<String, Node> values = new HashMap<>();
        final StringBuilder triples = new StringBuilder();
        final StringBuilder conditions = new StringBuilder();
        for (int i = 0; i < permissions.size(); i++) {
            final GrantPermission permission = permissions.get(i);
            addPermission(triples, values, GRANTS, grant, i, permission);
            values.put("constraints" + i, createLiteralDT(
                        AccessConstraint.toJson(permission.permission().constraints()), RDF.dtRDFJSON));
            final AccessClients clients = AccessClients.of(permission.permission().constraints());
            triples.append("?permission%1$d trellis:constraints ?constraints%1$d ; trellis:clientsExcluded %2$s .\n"
                    .formatted(i, clients.excluded()));
            for (final String client : clients.values()) {
                final String name = "client" + values.size();
                values.put(name, literal(client));
                triples.append("?permission%d trellis:%s ?%s .\n".formatted(i,
                            clients.excluded() ? "excludedClient" : "client", name));
            }
        }
        permissions.stream().flatMap(permission -> permission.targets().stream()).map(AccessTarget::resource)
            .distinct().forEach(resource -> {
                final String name = "resource" + values.size();
                values.put(name, resource);
                conditions.append("?%s dc:isPartOf* ?storage .\n".formatted(name));
            });
        create(GRANTS, grant, triples.toString(), conditions.toString(), values);
        if (getGrant(grant.storage(), grant.identifier(), null).isEmpty()) {
            throw new StorageConflictException("A target of an access grant is not in the storage " + grant.storage());
        }
    }

    @Override
    public Optional<AccessDocument> getGrant(final Node storage, final UUID identifier, final AccessViewer viewer) {
        final Map<String, Node> values = new HashMap<>();
        return get(storage, identifier, getGrantPatterns(storage, viewer, AccessFilter.ALL, values), values);
    }

    @Override
    public List<AccessDocument> getGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter,
            final UUID after, final int limit) {
        final Map<String, Node> values = new HashMap<>();
        return list(storage, getGrantPatterns(storage, viewer, filter, values), values, after, limit);
    }

    @Override
    public long countGrants(final Node storage, final AccessViewer viewer, final AccessFilter filter) {
        final Map<String, Node> values = new HashMap<>();
        return count(getGrantPatterns(storage, viewer, filter, values), values);
    }

    @Override
    public void revokeGrant(final Node storage, final UUID identifier) {
        update(rdfConnection, REVOKE, Map.of("grant", toIRI(identifier), STORAGE, storage, "now", literal(now())));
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

    private void create(final Node list, final AccessDocument document, final String triples, final String conditions,
            final Map<String, Node> values) {
        values.putAll(Map.of("list", list, DOCUMENT, toIRI(document.identifier()), STORAGE, document.storage(),
                    "created", literal(document.created()),
                    "content", createLiteralDT(document.content(), RDF.dtRDFJSON)));
        update(rdfConnection, CREATE.formatted(triples, conditions), values);
    }

    private Optional<AccessDocument> get(final Node storage, final UUID identifier, final String patterns,
            final Map<String, Node> values) {
        values.put(DOCUMENT, toIRI(identifier));
        return list(GET.formatted(patterns), values, qs -> toDocument(qs, identifier, storage)).stream().findFirst();
    }

    private List<AccessDocument> list(final Node storage, final String patterns, final Map<String, Node> values,
            final UUID after, final int limit) {
        String page = patterns;
        if (after != null) {
            values.put("after", literal(toIRI(after).getURI()));
            page += "FILTER (STR(?document) > ?after)";
        }
        return list(LIST.formatted(page, limit), values, qs ->
                toDocument(qs, toUUID(qs.getResource(DOCUMENT).asNode()), storage));
    }

    private List<AccessDocument> list(final String query, final Map<String, Node> values,
            final Function<QuerySolution, AccessDocument> mapper) {
        final List<AccessDocument> documents = new ArrayList<>();
        select(rdfConnection, query, values, qs -> documents.add(mapper.apply(qs)));
        return documents;
    }

    private long count(final String patterns, final Map<String, Node> values) {
        final AtomicLong count = new AtomicLong();
        select(rdfConnection, COUNT.formatted(patterns), values, qs -> count.set(qs.getLiteral("count").getLong()));
        return count.get();
    }

    private static AccessDocument toDocument(final QuerySolution qs, final UUID identifier, final Node storage) {
        return new AccessDocument(identifier, storage, getString(qs, "content"),
                Instant.parse(getString(qs, "created")));
    }

    /* Add the triples that a listing needs, and the values of their variables. */
    private static void addPermission(final StringBuilder triples, final Map<String, Node> values, final Node list,
            final AccessDocument document, final int index, final GrantPermission permission) {
        values.put("permission" + index, createURI(toIRI(document.identifier()).getURI() + "#permission" + index));
        values.put("assignee" + index, permission.assignee());
        values.put("actions" + index, literal(String.join(SEPARATOR,
                        permission.permission().actions().stream().map(AccessAction::name).toList())));
        triples.append("?permission%1$d trellis:assignee ?assignee%1$d ; trellis:actions ?actions%1$d .\n"
                .formatted(index));
        permission.targets().forEach(target ->
                addTarget(triples, values, list, "?permission" + index, target));
    }

    private static void addTarget(final StringBuilder patterns, final Map<String, Node> values, final Node list,
            final String subject, final AccessTarget target) {
        final String name = TARGET + values.size();
        patterns.append("%s trellis:%s ?%s .\n".formatted(subject, target.collection() ? "collection" : TARGET, name));
        values.put(name, REQUESTS.equals(list) ? literal(target.resource().getURI()) : target.resource());
    }

    private static String getRequestPatterns(final Node storage, final Node agent, final AccessFilter filter,
            final Map<String, Node> values) {
        if (agent == null) {
            return getPatterns(REQUESTS, storage, "", filter, values);
        }
        values.put("viewer", agent);
        return getPatterns(REQUESTS, storage, VISIBLE_REQUEST, filter, values);
    }

    private static String getGrantPatterns(final Node storage, final AccessViewer viewer, final AccessFilter filter,
            final Map<String, Node> values) {
        if (viewer == null) {
            return getPatterns(GRANTS, storage, "", filter, values);
        }
        values.put("viewer", viewer.agent());
        if (viewer.client() == null) {
            return getPatterns(GRANTS, storage, VISIBLE_WITHOUT_CLIENT, filter, values);
        }
        values.put("client", literal(viewer.client()));
        return getPatterns(GRANTS, storage, VISIBLE, filter, values);
    }

    /*
     * Get the patterns that find the documents, and add the values of their variables. Those that match the fewest
     * documents are first, because the order matters to the query engine.
     */
    private static String getPatterns(final Node list, final Node storage, final String visible,
            final AccessFilter filter, final Map<String, Node> values) {
        final StringBuilder patterns = new StringBuilder();
        if (!AccessFilter.ALL.equals(filter)) {
            patterns.append("GRAPH ?document {\n");
            filter.targets().forEach(target -> addTarget(patterns, values, list, "?match", target));
            if (filter.assignee() != null) {
                patterns.append("?match trellis:assignee ?assignee .\n");
                values.put("assignee", filter.assignee());
            }
            patterns.append("?match trellis:actions ?actions .\n");
            filter.actions().forEach(action ->
                    patterns.append("FILTER (CONTAINS(?actions, \"%s\"))\n".formatted(action)));
            patterns.append("}\n");
        }
        values.put("list", list);
        values.put(STORAGE, storage);
        return patterns.append(visible).append(ACTIVE).toString();
    }
}

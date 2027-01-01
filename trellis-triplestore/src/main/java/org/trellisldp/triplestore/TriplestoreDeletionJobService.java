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
import static java.util.UUID.randomUUID;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.sparql.core.Var;
import org.apache.jena.sparql.syntax.syntaxtransform.QueryTransformOps;
import org.apache.jena.sparql.syntax.syntaxtransform.UpdateTransformOps;
import org.apache.jena.update.UpdateFactory;
import org.trellisldp.api.DeletionJob;
import org.trellisldp.api.DeletionJob.State;
import org.trellisldp.api.DeletionJobService;
import org.trellisldp.api.TrellisRuntimeException;

/**
 * A service that stores deletion jobs in a triplestore.
 *
 * <p>The jobs have a named graph of their own, which is not part of any resource. A triplestore runs each update in one
 * transaction, so the conditions are part of the updates. An update doesn't report whether it changed anything, so the
 * job is read afterwards.
 */
@ApplicationScoped
public class TriplestoreDeletionJobService implements DeletionJobService {

    private static final int MAX_ATTEMPTS = 5;

    private static final String PREFIXES = """
        PREFIX dc: <http://purl.org/dc/terms/>
        PREFIX trellis: <http://www.trellisldp.org/ns/trellis#>
        """;

    private static final String SELECT = PREFIXES + """
        SELECT ?identifier ?target ?agent ?delegatedBy ?client ?baseUrl ?state ?checked ?deleted ?error
            ?created ?finished ?claim
        WHERE { GRAPH trellis:DeletionJobs {
            %s
            ?job dc:identifier ?identifier ; trellis:target ?target ; trellis:agent ?agent ; trellis:baseUrl ?baseUrl ;
                trellis:state ?state ;
                trellis:checked ?checked ; trellis:deleted ?deleted ; dc:created ?created .
            OPTIONAL { ?job trellis:delegatedBy ?delegatedBy }
            OPTIONAL { ?job trellis:client ?client }
            OPTIONAL { ?job trellis:error ?error }
            OPTIONAL { ?job trellis:finished ?finished }
            OPTIONAL { ?job trellis:claim ?claim }
        } }""";

    private static final String CREATE = PREFIXES + """
        INSERT { GRAPH trellis:DeletionJobs {
            ?job dc:identifier ?id ; trellis:target ?newTarget ; trellis:agent ?newAgent ;
                trellis:baseUrl ?newBaseUrl ; trellis:state "PENDING" ;
                trellis:checked 0 ; trellis:deleted 0 ; dc:created ?now ; dc:modified ?now .
            %s
        } }
        WHERE { FILTER NOT EXISTS { GRAPH trellis:DeletionJobs {
            ?other trellis:target ?newTarget
            FILTER NOT EXISTS { ?other trellis:finished ?date }
        } } }""";

    private static final String CLAIM = PREFIXES + """
        DELETE { GRAPH trellis:DeletionJobs {
            ?job trellis:state ?state ; dc:modified ?modified ; trellis:claim ?claim } }
        INSERT { GRAPH trellis:DeletionJobs {
            ?job trellis:state "RUNNING" ; dc:modified ?now ; trellis:claim ?newClaim } }
        WHERE {
            { SELECT ?job WHERE {
                GRAPH trellis:DeletionJobs { ?job trellis:state ?s ; dc:modified ?m ; dc:created ?c }
                FILTER (?s = "PENDING" || (?s = "RUNNING" && ?m <= ?expired))
            } ORDER BY ?c LIMIT 1 }
            GRAPH trellis:DeletionJobs {
                ?job trellis:state ?state ; dc:modified ?modified .
                OPTIONAL { ?job trellis:claim ?claim }
            }
        }""";

    private static final String PROGRESS = PREFIXES + """
        DELETE { GRAPH trellis:DeletionJobs {
            ?job trellis:checked ?checked ; trellis:deleted ?deleted ; dc:modified ?modified } }
        INSERT { GRAPH trellis:DeletionJobs {
            ?job trellis:checked ?newChecked ; trellis:deleted ?newDeleted ; dc:modified ?now } }
        WHERE { GRAPH trellis:DeletionJobs {
            ?job trellis:claim ?currentClaim ; trellis:state "RUNNING" ;
                trellis:checked ?checked ; trellis:deleted ?deleted ; dc:modified ?modified } }""";

    private static final String FINISH = PREFIXES + """
        DELETE { GRAPH trellis:DeletionJobs { ?job trellis:state "RUNNING" ; dc:modified ?modified } }
        INSERT { GRAPH trellis:DeletionJobs {
            ?job trellis:state ?newState ; dc:modified ?now ; trellis:finished ?now .
            %s
        } }
        WHERE { GRAPH trellis:DeletionJobs {
            ?job trellis:claim ?currentClaim ; trellis:state "RUNNING" ; dc:modified ?modified } }""";

    private static final String REMOVE = PREFIXES + """
        DELETE { GRAPH trellis:DeletionJobs { ?job ?p ?o } }
        WHERE { GRAPH trellis:DeletionJobs { ?job trellis:finished ?date ; ?p ?o } FILTER (?date < ?before) }""";

    @Inject
    RDFConnection rdfConnection;

    @Override
    public DeletionJob create(final Node target, final Node agent, final Node delegatedBy,
            final String clientIdentifier, final String baseUrl) {
        // The unfinished job can finish between the update and the query, and then a new one is needed
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            final UUID identifier = randomUUID();
            final Map<String, Node> values = new HashMap<>(Map.of("job", toIRI(identifier), "id", literal(identifier),
                        "newTarget", target, "newAgent", agent, "newBaseUrl", literal(baseUrl), "now", literal(now())));
            final StringBuilder optional = new StringBuilder();
            if (delegatedBy != null) {
                values.put("newDelegate", delegatedBy);
                optional.append("?job trellis:delegatedBy ?newDelegate . ");
            }
            if (clientIdentifier != null) {
                values.put("newClient", literal(clientIdentifier));
                optional.append("?job trellis:client ?newClient .");
            }
            update(CREATE.formatted(optional), values);
            final Optional<DeletionJob> job = get(identifier).or(() -> find("""
                        ?job trellis:target ?value FILTER NOT EXISTS { ?job trellis:finished ?date }""", target));
            if (job.isPresent()) {
                return job.get();
            }
        }
        throw new TrellisRuntimeException("Could not create a deletion job for " + target);
    }

    @Override
    public Optional<DeletionJob> get(final UUID identifier) {
        return find("?job dc:identifier ?value .", literal(identifier));
    }

    @Override
    public Optional<DeletionJob> claim(final Duration timeout) {
        final Node claim = literal(randomUUID());
        final Instant time = now();
        update(CLAIM, Map.of("newClaim", claim, "now", literal(time), "expired", literal(time.minus(timeout))));
        return find("?job trellis:claim ?value .", claim);
    }

    @Override
    public boolean recordProgress(final DeletionJob job, final long checked, final long deleted) {
        return updateClaimed(PROGRESS, job, State.RUNNING, Map.of("newChecked", literal(checked),
                    "newDeleted", literal(deleted)));
    }

    @Override
    public boolean succeed(final DeletionJob job) {
        return updateClaimed(FINISH.formatted(""), job, State.SUCCEEDED,
                Map.of("newState", literal(State.SUCCEEDED)));
    }

    @Override
    public boolean fail(final DeletionJob job, final String error) {
        return updateClaimed(FINISH.formatted("?job trellis:error ?newError ."), job, State.FAILED,
                Map.of("newState", literal(State.FAILED), "newError", literal(error)));
    }

    @Override
    public void removeFinished(final Instant before) {
        update(REMOVE, Map.of("before", literal(before)));
    }

    private boolean updateClaimed(final String update, final DeletionJob job, final State state,
            final Map<String, Node> values) {
        if (job.claim().isEmpty()) {
            return false;
        }
        final Map<String, Node> allValues = new HashMap<>(values);
        allValues.put("job", toIRI(job.identifier()));
        allValues.put("currentClaim", literal(job.claim().get()));
        allValues.put("now", literal(now()));
        update(update, allValues);
        return get(job.identifier()).filter(stored -> stored.claim().equals(job.claim()))
            .filter(stored -> stored.state() == state).isPresent();
    }

    private void update(final String update, final Map<String, Node> values) {
        final Map<Var, Node> variables = new HashMap<>();
        values.forEach((name, value) -> variables.put(Var.alloc(name), value));
        try {
            rdfConnection.update(UpdateTransformOps.transform(UpdateFactory.create(update), variables));
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Could not update deletion jobs", ex);
        }
    }

    private Optional<DeletionJob> find(final String pattern, final Node value) {
        final List<DeletionJob> jobs = new ArrayList<>();
        try {
            rdfConnection.querySelect(QueryTransformOps.replaceVars(QueryFactory.create(SELECT.formatted(pattern)),
                        Map.of(Var.alloc("value"), value)), qs -> jobs.add(toJob(qs)));
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Could not read deletion jobs", ex);
        }
        return jobs.stream().findFirst();
    }

    private static DeletionJob toJob(final QuerySolution qs) {
        return new DeletionJob(UUID.fromString(getString(qs, "identifier")), qs.get("target").asNode(),
                qs.get("agent").asNode(), Optional.ofNullable(qs.get("delegatedBy")).map(RDFNode::asNode),
                getOptional(qs, "client"), getString(qs, "baseUrl"), State.valueOf(getString(qs, "state")),
                qs.getLiteral("checked").getLong(), qs.getLiteral("deleted").getLong(), getOptional(qs, "error"),
                Instant.parse(getString(qs, "created")), getOptional(qs, "finished").map(Instant::parse),
                getOptional(qs, "claim").map(UUID::fromString));
    }

    private static String getString(final QuerySolution qs, final String name) {
        return qs.getLiteral(name).getLexicalForm();
    }

    private static Optional<String> getOptional(final QuerySolution qs, final String name) {
        return qs.contains(name) ? Optional.of(getString(qs, name)) : Optional.empty();
    }

    private static Node toIRI(final UUID identifier) {
        return createURI("urn:uuid:" + identifier);
    }

    private static Node literal(final Instant date) {
        return createLiteralDT(date.toString(), XSDDatatype.XSDdateTime);
    }

    private static Node literal(final long number) {
        return createLiteralDT(Long.toString(number), XSDDatatype.XSDinteger);
    }

    private static Node literal(final Object value) {
        return createLiteralString(value.toString());
    }
}

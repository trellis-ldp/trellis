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
import static java.util.Arrays.stream;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Stream.builder;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.query.DatasetFactory.createTxnMem;
import static org.apache.jena.query.DatasetFactory.wrap;
import static org.apache.jena.rdfconnection.RDFConnectionRemote.service;
import static org.apache.jena.system.Txn.executeWrite;
import static org.apache.jena.tdb2.DatabaseMgr.connectDatasetGraph;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.api.TrellisUtils.normalizeIdentifier;
import static org.trellisldp.triplestore.TriplestoreUtils.LINKSET;
import static org.trellisldp.triplestore.TriplestoreUtils.OBJECT;
import static org.trellisldp.triplestore.TriplestoreUtils.PREDICATE;
import static org.trellisldp.triplestore.TriplestoreUtils.SUBJECT;
import static org.trellisldp.triplestore.TriplestoreUtils.TYPE;
import static org.trellisldp.triplestore.TriplestoreUtils.getObject;
import static org.trellisldp.triplestore.TriplestoreUtils.getPredicate;
import static org.trellisldp.triplestore.TriplestoreUtils.getSubject;
import static org.trellisldp.triplestore.TriplestoreUtils.getType;
import static org.trellisldp.vocabulary.Trellis.DeletedResource;
import static org.trellisldp.vocabulary.Trellis.PreferAccessControl;
import static org.trellisldp.vocabulary.Trellis.PreferAudit;
import static org.trellisldp.vocabulary.Trellis.PreferServerManaged;
import static org.trellisldp.vocabulary.Trellis.PreferUserManaged;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.NodeFactory;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.Query;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.core.Var;
import org.apache.jena.sparql.engine.binding.BindingFactory;
import org.apache.jena.sparql.expr.E_GreaterThan;
import org.apache.jena.sparql.expr.E_NotExists;
import org.apache.jena.sparql.expr.E_Str;
import org.apache.jena.sparql.expr.Expr;
import org.apache.jena.sparql.expr.ExprVar;
import org.apache.jena.sparql.expr.NodeValue;
import org.apache.jena.sparql.expr.aggregate.AggCount;
import org.apache.jena.sparql.modify.request.QuadAcc;
import org.apache.jena.sparql.modify.request.QuadDataAcc;
import org.apache.jena.sparql.modify.request.UpdateDataInsert;
import org.apache.jena.sparql.modify.request.UpdateDeleteInsert;
import org.apache.jena.sparql.syntax.Element;
import org.apache.jena.sparql.syntax.ElementData;
import org.apache.jena.sparql.syntax.ElementFilter;
import org.apache.jena.sparql.syntax.ElementGroup;
import org.apache.jena.sparql.syntax.ElementNamedGraph;
import org.apache.jena.sparql.syntax.ElementOptional;
import org.apache.jena.sparql.syntax.ElementPathBlock;
import org.apache.jena.sparql.syntax.ElementSubQuery;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.apache.jena.update.UpdateRequest;
import org.apache.jena.vocabulary.RDF;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.IdentifierService;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.StorageConflictException;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;

/**
 * A triplestore-based implementation of the Trellis ResourceService API.
 */
@ApplicationScoped
public class TriplestoreResourceService implements ResourceService {

    /** Copied from trellis-http in order to avoid an explicit dependency. */
    private static final String CONFIG_HTTP_EXTENSION_GRAPHS = "trellis.http.extension-graphs";
    /** The configuration key used to set where the RDF is stored. */
    public static final String CONFIG_TRIPLESTORE_RDF_LOCATION = "trellis.triplestore.rdf-location";
    /** The configuration key used to set whether the LDP type should be included in the body of the RDF. */
    public static final String CONFIG_TRIPLESTORE_LDP_TYPE = "trellis.triplestore.ldp-type";

    private static final String MODIFIED = "modified";
    private static final String BINARY = "binary";
    private static final String FORMAT = "format";
    private static final String SIZE = "size";
    private static final String COUNT = "count";

    private static final Logger LOGGER = getLogger(TriplestoreResourceService.class);
    private static final String ACL_EXT = "acl";
    private static final Var MEMBER = Var.alloc("member");

    private final Set<Node> supportedIxnModels = Set.of(LDP.Resource, LDP.RDFSource, LDP.NonRDFSource, LDP.Container,
            LDP.BasicContainer, LDP.DirectContainer, LDP.IndirectContainer);

    private Supplier<String> supplier;
    private Map<String, Node> extensions;

    @Inject
    @ConfigProperty(name = CONFIG_TRIPLESTORE_LDP_TYPE,
                    defaultValue = "true")
    boolean includeLdpType = true;

    @Inject
    @ConfigProperty(name = CONFIG_HTTP_EXTENSION_GRAPHS)
    Optional<String> extensionGraphConfig = Optional.empty();

    @Inject
    RDFConnection rdfConnection;

    @Inject
    IdentifierService idService;

    @Override
    public void delete(final Metadata metadata) {
        LOGGER.debug("Deleting: {}", metadata.getIdentifier());
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            final Instant eventTime = now();
            dataset.add(PreferServerManaged, metadata.getIdentifier(), DC.type, DeletedResource);
            dataset.add(PreferServerManaged, metadata.getIdentifier(), type, LDP.Resource);
            // A container that has members can't be deleted
            storeResource(metadata.getIdentifier(), dataset, eventTime, OperationType.DELETE,
                    memberPattern(MEMBER, metadata.getIdentifier()));
        } catch (final StorageConflictException ex) {
            throw ex;
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Error deleting resource: " + metadata.getIdentifier(), ex);
        } finally {
            dataset.close();
        }
    }

    @Override
    public void create(final Metadata metadata, final DatasetGraph dataset) {
        LOGGER.debug("Creating: {}", metadata.getIdentifier());
        createOrReplace(metadata, dataset, OperationType.CREATE);
    }

    @Override
    public void replace(final Metadata metadata, final DatasetGraph dataset) {
        LOGGER.debug("Persisting: {}", metadata.getIdentifier());
        createOrReplace(metadata, dataset, OperationType.REPLACE);
    }

    private void createOrReplace(final Metadata metadata, final DatasetGraph dataset, final OperationType operation) {
        final Instant eventTime = now();

        // Set the LDP type
        dataset.add(PreferServerManaged, metadata.getIdentifier(), type, metadata.getInteractionModel());

        // Relocate some user-managed triples into the server-managed graph
        metadata.getMembershipResource().ifPresent(member -> {
            dataset.add(PreferServerManaged, metadata.getIdentifier(), LDP.member, normalizeIdentifier(member));
            dataset.add(PreferServerManaged, metadata.getIdentifier(), LDP.membershipResource, member);
        });

        metadata.getMemberRelation().ifPresent(relation ->
                dataset.add(PreferServerManaged, metadata.getIdentifier(), LDP.hasMemberRelation, relation));

        metadata.getMemberOfRelation().ifPresent(relation ->
                dataset.add(PreferServerManaged, metadata.getIdentifier(), LDP.isMemberOfRelation, relation));

        if (List.of(LDP.IndirectContainer, LDP.DirectContainer).contains(metadata.getInteractionModel())) {
            dataset.add(PreferServerManaged, metadata.getIdentifier(), LDP.insertedContentRelation,
                    metadata.getInsertedContentRelation().orElse(LDP.MemberSubject));
        }

        // Set the parent relationship
        metadata.getContainer().ifPresent(parent ->
                dataset.add(PreferServerManaged, metadata.getIdentifier(), DC.isPartOf, parent));

        metadata.getBinary().ifPresent(binary -> {
            dataset.add(PreferServerManaged, metadata.getIdentifier(), DC.hasPart, binary.getIdentifier());
            binary.getMimeType().map(NodeFactory::createLiteralString).ifPresent(mimeType ->
                    dataset.add(PreferServerManaged, binary.getIdentifier(), DC.format, mimeType));
            binary.getSize().map(size -> createLiteralDT(size.toString(), XSDDatatype.XSDlong)).ifPresent(size ->
                    dataset.add(PreferServerManaged, binary.getIdentifier(), DC.extent, size));
        });

        metadata.getLinkset().map(linkset -> createLiteralDT(linkset.toJson(), RDF.dtRDFJSON)).ifPresent(linkset ->
                dataset.add(PreferServerManaged, metadata.getIdentifier(), LINKSET, linkset));

        // A resource can't be stored in a container that has been deleted
        storeResource(metadata.getIdentifier(), dataset, eventTime, operation,
                metadata.getContainer().map(TriplestoreResourceService::deletedPattern).orElse(null));
    }

    private void storeResource(final Node identifier, final DatasetGraph dataset,
            final Instant eventTime, final OperationType type, final Element conflict) {
        final Node time = createLiteralDT(eventTime.toString(), XSDDatatype.XSDdateTime);
        final boolean stored;
        try {
            rdfConnection.update(buildUpdateRequest(identifier, time, dataset, type, conflict));
            // An update does not report whether it changed anything
            stored = conflict == null || rdfConnection.queryAsk(buildStoredQuery(identifier, type, conflict));
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Could not update data for " + identifier, ex);
        }
        if (!stored) {
            throw new StorageConflictException(type == OperationType.DELETE ? "Cannot delete non-empty containers"
                    : "Cannot store a resource in a deleted container");
        }
    }

    /**
     * Find out whether an update was made. This is equivalent to the SPARQL below, where the first pattern is
     * different for a deleted resource.
     *
     * <pre><code>
     * ASK {
     *   GRAPH trellis:PreferServerManaged { IDENTIFIER dc:isPartOf ?object }
     *   FILTER NOT EXISTS { CONFLICT }
     * }
     * </code></pre>
     */
    private static Query buildStoredQuery(final Node identifier, final OperationType operation,
            final Element conflict) {
        final Query query = new Query();
        query.setQueryAskType();
        query.setQueryPattern(unless(conflict, operation == OperationType.DELETE ? deletedPattern(identifier)
                    : memberPattern(identifier, OBJECT)));
        return query;
    }

    private static Element memberPattern(final Node member, final Node container) {
        return serverManaged(triple(member, DC.isPartOf, container));
    }

    private static Element deletedPattern(final Node identifier) {
        return serverManaged(triple(identifier, DC.type, DeletedResource));
    }

    private static Element serverManaged(final Triple triple) {
        final ElementPathBlock block = new ElementPathBlock();
        block.addTriple(triple);
        return new ElementNamedGraph(PreferServerManaged, block);
    }

    private static ElementGroup unless(final Element conflict, final Element... patterns) {
        final ElementGroup group = new ElementGroup();
        for (final Element pattern : patterns) {
            group.addElement(pattern);
        }
        if (conflict != null) {
            // The syntax requires a group here, and a remote triplestore receives the request as text
            final ElementGroup condition = new ElementGroup();
            condition.addElement(conflict);
            group.addElement(new ElementFilter(new E_NotExists(condition)));
        }
        return group;
    }

    private static UpdateDeleteInsert deleteUnless(final Element conflict, final Quad... quads) {
        final UpdateDeleteInsert update = new UpdateDeleteInsert();
        final Element[] patterns = new Element[quads.length];
        for (int i = 0; i < quads.length; i++) {
            update.getDeleteAcc().addQuad(quads[i]);
            final ElementPathBlock block = new ElementPathBlock();
            block.addTriple(quads[i].asTriple());
            patterns[i] = new ElementNamedGraph(quads[i].getGraph(), block);
        }
        update.setElement(unless(conflict, patterns));
        return update;
    }

    private Node getExtIRI(final Node identifier, final String ext) {
        return createURI(identifier.getURI() + "?ext=" + ext);
    }

    private enum OperationType {
        DELETE, CREATE, REPLACE
    }

    /**
     * This is equivalent to the SPARQL below. A triplestore runs the whole request in one transaction. Every part of it
     * has the same condition, so nothing is changed if there is a conflict.
     *
     * <pre><code>
     * DELETE { GRAPH IDENTIFIER { ?s ?p ?o } }
     *   WHERE { GRAPH IDENTIFIER { ?s ?p ?o } FILTER NOT EXISTS { CONFLICT } };
     * DELETE { GRAPH IDENTIFIER?ext=acl { ?s ?p ?o } }
     *   WHERE { GRAPH IDENTIFIER?ext=acl { ?s ?p ?o } FILTER NOT EXISTS { CONFLICT } };
     * DELETE { GRAPH trellis:PreferServerManaged {
     *     IDENTIFIER a ldp:NonRDFSource .
     *     IDENTIFIER dc:hasPart ?s .
     *     ?s ?p ?o } }
     *   WHERE { GRAPH trellis:PreferServerManaged {
     *     IDENTIFIER a ldp:NonRDFSource .
     *     IDENTIFIER dc:hasPart ?s .
     *     ?s ?p ?o } FILTER NOT EXISTS { CONFLICT } };
     * DELETE { GRAPH trellis:PreferServerManaged { IDENTIFIER ?p ?o } }
     *   WHERE { GRAPH trellis:PreferServerManaged { IDENTIFIER ?p ?o } FILTER NOT EXISTS { CONFLICT } };
     * INSERT {
     *   GRAPH IDENTIFIER { ... }
     *   GRAPH IDENTIFIER?ext=acl { ... }
     *   GRAPH trellis:PreferServerManaged { ... }
     *   GRAPH IDENTIFIER?ext=audit { ... }
     * } WHERE { FILTER NOT EXISTS { CONFLICT } }
     * </code></pre>
     */
    private UpdateRequest buildUpdateRequest(final Node identifier, final Node time, final DatasetGraph dataset,
            final OperationType operation, final Element conflict) {

        // Set the time
        dataset.add(PreferServerManaged, identifier, DC.modified, time);

        final UpdateRequest req = new UpdateRequest();
        req.add(deleteUnless(conflict, Quad.create(identifier, SUBJECT, PREDICATE, OBJECT)));
        extensions.forEach((ext, graph) ->
            req.add(deleteUnless(conflict, Quad.create(getExtIRI(identifier, ext), SUBJECT, PREDICATE, OBJECT))));

        req.add(deleteUnless(conflict,
                    Quad.create(PreferServerManaged, identifier, type, LDP.NonRDFSource),
                    Quad.create(PreferServerManaged, identifier, DC.hasPart, SUBJECT),
                    Quad.create(PreferServerManaged, SUBJECT, PREDICATE, OBJECT)));
        req.add(deleteUnless(conflict, Quad.create(PreferServerManaged, identifier, PREDICATE, OBJECT)));

        final UpdateDeleteInsert insert = new UpdateDeleteInsert();
        final QuadAcc sink = insert.getInsertAcc();
        dataset.stream().filter(q -> PreferServerManaged.equals(q.getGraph())).forEach(sink::addQuad);
        if (operation != OperationType.DELETE) {
            dataset.getGraph(PreferUserManaged).stream()
                    .map(t -> Quad.create(identifier, t)).forEach(sink::addQuad);
            dataset.getGraph(PreferAudit).stream()
                    .map(t -> Quad.create(getExtIRI(identifier, "audit"), t)).forEach(sink::addQuad);
            extensions.forEach((ext, graph) ->
                    dataset.getGraph(graph).stream()
                        .map(t -> Quad.create(getExtIRI(identifier, ext), t)).forEach(sink::addQuad));
        }
        insert.setElement(unless(conflict));
        req.add(insert);

        return req;
    }

    /**
     * This code is equivalent to the SPARQL query below.
     *
     * <pre><code>
     * WITH trellis:PreferServerManaged
     *   DELETE { IDENTIFIER dc:modified ?time }
     *   INSERT { IDENTIFIER dc:modified TIME }
     *   WHERE { IDENTIFIER dc:modified ?time } .
     * </code></pre>
     */
    private UpdateRequest buildUpdateModificationRequest(final Node identifier, final Node time) {
        final UpdateRequest req = new UpdateRequest();
        final Var modified = Var.alloc(MODIFIED);
        final UpdateDeleteInsert modify = new UpdateDeleteInsert();
        modify.setWithIRI(PreferServerManaged);
        modify.getDeleteAcc().addTriple(triple(identifier, DC.modified, modified));
        modify.getInsertAcc().addTriple(triple(identifier, DC.modified, time));
        final ElementGroup eg = new ElementGroup();
        final ElementPathBlock epb = new ElementPathBlock();
        epb.addTriple(triple(identifier, DC.modified, modified));
        eg.addElement(epb);
        modify.setElement(eg);
        req.add(modify);
        return req;
    }

    /**
     * This code is equivalent to the SPARQL queries below.
     *
     * <pre><code>
     * SELECT ?object WHERE {
     *   GRAPH trellis:PreferServerManaged { IDENTIFIER rdf:type ?object }
     * }
     * </code></pre>
     *
     * <pre><code>
     * INSERT DATA {
     *   GRAPH trellis:PreferServerManaged {
     *     IDENTIFIER rdf:type ldp:Container ;
     *                dc:modified "NOW"^^xsd:dateTime }
     *   GRAPH IDENTIFIER?ext=audit {
     *     IDENTIFIER prov:wasGeneratedBy [
     *       rdf:type prov:Activity , as:Create ;
     *       prov:wasAssociatedWith trellis:AdministorAgent ;
     *       prov:atTime "TIME"^^xsd:dateTime ] }
     *   GRAPH IDENTIFIER?ext=acl {
     *     IDENTIFIER acl:mode acl.Read , acl:Write , acl:Control ;
     *       acl:agentClass foaf:Agent ;
     *       acl:accessTo IDENTIFIER }
     * }
     *
     * </code></pre>
     */
    @PostConstruct
    public void initialize() {
        extensions = extensionGraphConfig.map(TriplestoreResourceService::buildExtensionMap)
            .orElseGet(() -> Map.of(ACL_EXT, PreferAccessControl));
        supplier = idService.getSupplier();

        final Node root = createIRI(TRELLIS_DATA_PREFIX);
        final Query q = new Query();
        q.setQuerySelectType();
        q.addResultVar(OBJECT);

        final ElementPathBlock epb = new ElementPathBlock();
        epb.addTriple(triple(root, type, OBJECT));

        final ElementNamedGraph ng = new ElementNamedGraph(PreferServerManaged, epb);

        final ElementGroup elg = new ElementGroup();
        elg.addElement(ng);

        q.setQueryPattern(elg);

        final Stream.Builder<Node> builder = builder();
        rdfConnection.querySelect(q, qs -> builder.accept(getObject(qs)));
        if (builder.build().findFirst().isEmpty()) {
            final Node time = createLiteralDT(now().toString(), XSDDatatype.XSDdateTime);
            final Node auth = createIRI(TRELLIS_DATA_PREFIX + "#auth");
            final UpdateRequest update = new UpdateRequest();

            final QuadDataAcc sink = new QuadDataAcc();
            sink.addQuad(Quad.create(PreferServerManaged, triple(root, type,
                            LDP.BasicContainer)));
            sink.addQuad(Quad.create(PreferServerManaged, triple(root, DC.modified,
                            time)));

            sink.addQuad(Quad.create(getExtIRI(root, ACL_EXT), triple(auth, ACL.mode,
                            ACL.Read)));
            sink.addQuad(Quad.create(getExtIRI(root, ACL_EXT), triple(auth, ACL.mode,
                            ACL.Write)));
            sink.addQuad(Quad.create(getExtIRI(root, ACL_EXT), triple(auth, ACL.mode,
                            ACL.Control)));
            sink.addQuad(Quad.create(getExtIRI(root, ACL_EXT), triple(auth, ACL.agentClass,
                            FOAF.Agent.asNode())));
            sink.addQuad(Quad.create(getExtIRI(root, ACL_EXT), triple(auth, ACL.accessTo,
                            root)));

            update.add(new UpdateDataInsert(sink));
            rdfConnection.update(update);
        }
        LOGGER.info("Initialized Trellis Triplestore Resource Service");
    }

    @Override
    public Resource get(final Node identifier) {
        return TriplestoreResource.findResource(rdfConnection, identifier, extensions, includeLdpType);
    }

    /**
     * {@inheritDoc}
     *
     * <p>This code is equivalent to the SPARQL query below. The limit is in the subquery, so that the other properties
     * are only read for the members in the result, and not for every member of the container.
     *
     * <pre><code>
     * SELECT ?subject ?type ?modified ?binary ?format ?size
     * WHERE {
     *   {
     *     SELECT ?subject
     *     WHERE {
     *       GRAPH trellis:PreferServerManaged {
     *         ?subject dc:isPartOf IDENTIFIER
     *         FILTER (STR(?subject) &gt; "AFTER")
     *       }
     *     }
     *     ORDER BY STR(?subject)
     *     LIMIT limit
     *   }
     *   GRAPH trellis:PreferServerManaged {
     *     ?subject rdf:type ?type .
     *     ?subject dc:modified ?modified .
     *     OPTIONAL {
     *       ?subject dc:hasPart ?binary .
     *       OPTIONAL { ?binary dc:format ?format }
     *       OPTIONAL { ?binary dc:extent ?size }
     *     }
     *   }
     * }
     * ORDER BY STR(?subject)
     * </code></pre>
     */
    @Override
    public List<ContainerMember> getMembers(final Node identifier, final Node after, final int limit) {
        final Var modified = Var.alloc(MODIFIED);
        final Var binary = Var.alloc(BINARY);
        final Var format = Var.alloc(FORMAT);
        final Var size = Var.alloc(SIZE);
        final Expr member = new E_Str(new ExprVar(SUBJECT));

        final ElementPathBlock containment = new ElementPathBlock();
        containment.addTriple(triple(SUBJECT, DC.isPartOf, normalizeIdentifier(identifier)));
        final ElementGroup members = new ElementGroup();
        members.addElement(containment);
        if (after != null) {
            members.addElement(new ElementFilter(new E_GreaterThan(member, NodeValue.makeString(after.getURI()))));
        }

        final Query page = new Query();
        page.setQuerySelectType();
        page.addResultVar(SUBJECT);
        page.setQueryPattern(new ElementNamedGraph(PreferServerManaged, members));
        page.addOrderBy(member, Query.ORDER_ASCENDING);
        page.setLimit(limit);

        final ElementPathBlock properties = new ElementPathBlock();
        properties.addTriple(triple(SUBJECT, type, TYPE));
        properties.addTriple(triple(SUBJECT, DC.modified, modified));

        final ElementPathBlock location = new ElementPathBlock();
        location.addTriple(triple(SUBJECT, DC.hasPart, binary));
        final ElementPathBlock mediaType = new ElementPathBlock();
        mediaType.addTriple(triple(binary, DC.format, format));
        final ElementPathBlock extent = new ElementPathBlock();
        extent.addTriple(triple(binary, DC.extent, size));
        final ElementGroup content = new ElementGroup();
        content.addElement(location);
        content.addElement(new ElementOptional(mediaType));
        content.addElement(new ElementOptional(extent));

        final ElementGroup details = new ElementGroup();
        details.addElement(properties);
        details.addElement(new ElementOptional(content));

        final ElementGroup elg = new ElementGroup();
        elg.addElement(new ElementSubQuery(page));
        elg.addElement(new ElementNamedGraph(PreferServerManaged, details));

        final Query q = new Query();
        q.setQuerySelectType();
        List.of(SUBJECT, TYPE, modified, binary, format, size).forEach(q::addResultVar);
        q.setQueryPattern(elg);
        q.addOrderBy(member, Query.ORDER_ASCENDING);

        final List<ContainerMember> results = new ArrayList<>();
        rdfConnection.querySelect(q, qs -> results.add(readMember(qs)));
        return results;
    }

    /**
     * {@inheritDoc}
     *
     * <p>This code is equivalent to the SPARQL query below.
     *
     * <pre><code>
     * SELECT (COUNT(*) AS ?count)
     * WHERE { GRAPH trellis:PreferServerManaged { ?subject dc:isPartOf IDENTIFIER } }
     * </code></pre>
     */
    @Override
    public long countMembers(final Node identifier) {
        final ElementPathBlock epb = new ElementPathBlock();
        epb.addTriple(triple(SUBJECT, DC.isPartOf, normalizeIdentifier(identifier)));

        final Query q = new Query();
        q.setQuerySelectType();
        q.addResultVar(Var.alloc(COUNT), q.allocAggregate(new AggCount()));
        q.setQueryPattern(new ElementNamedGraph(PreferServerManaged, epb));

        final AtomicLong count = new AtomicLong();
        rdfConnection.querySelect(q, qs -> count.set(qs.getLiteral(COUNT).getLong()));
        return count.get();
    }

    /**
     * {@inheritDoc}
     *
     * <p>This code is equivalent to the SPARQL query below.
     *
     * <pre><code>
     * SELECT ?subject ?predicate ?object
     * WHERE {
     *   VALUES ?subject { IDENTIFIERS }
     *   VALUES ?predicate { PREDICATES }
     *   GRAPH ?subject { ?subject ?predicate ?object }
     * }
     * </code></pre>
     */
    @Override
    public List<Triple> getProperties(final Collection<Node> identifiers, final Collection<Node> predicates) {
        final ElementPathBlock epb = new ElementPathBlock();
        epb.addTriple(triple(SUBJECT, PREDICATE, OBJECT));

        final ElementGroup elg = new ElementGroup();
        elg.addElement(values(SUBJECT, identifiers));
        elg.addElement(values(PREDICATE, predicates));
        elg.addElement(new ElementNamedGraph(SUBJECT, epb));

        final Query q = new Query();
        q.setQuerySelectType();
        List.of(SUBJECT, PREDICATE, OBJECT).forEach(q::addResultVar);
        q.setQueryPattern(elg);

        final List<Triple> results = new ArrayList<>();
        rdfConnection.querySelect(q, qs ->
                results.add(Triple.create(getSubject(qs), getPredicate(qs), getObject(qs))));
        return results;
    }

    private static ElementData values(final Var name, final Collection<Node> nodes) {
        final ElementData data = new ElementData();
        data.add(name);
        nodes.forEach(node -> data.add(BindingFactory.binding(name, node)));
        return data;
    }

    private static ContainerMember readMember(final QuerySolution qs) {
        final Optional<BinaryMetadata> binary = Optional.ofNullable(qs.getResource(BINARY))
            .map(location -> BinaryMetadata.builder(location.asNode())
                    .mimeType(qs.contains(FORMAT) ? qs.getLiteral(FORMAT).getLexicalForm() : null)
                    .size(qs.contains(SIZE) ? qs.getLiteral(SIZE).getLong() : null).build());
        return new ContainerMember(getSubject(qs), getType(qs),
                Instant.parse(qs.getLiteral(MODIFIED).getLexicalForm()), binary);
    }

    @Override
    public String generateIdentifier() {
        return supplier.get();
    }

    @Override
    public void add(final Node id, final DatasetGraph dataset) {
        final Node graphName = createIRI(id.getURI() + "?ext=audit");
        final DatasetGraph data = DatasetGraphFactory.create();
        try {
            dataset.getGraph(PreferAudit).stream().map(t -> Quad.create(graphName, t)).forEach(data::add);
            executeWrite(rdfConnection, () -> rdfConnection.loadDataset(wrap(data)));
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Error storing audit dataset for " + id, ex);
        } finally {
            data.close();
        }
    }

    @Override
    public void touch(final Node identifier) {
        final Node time = createLiteralDT(now().toString(), XSDDatatype.XSDdateTime);
        try {
            rdfConnection.update(buildUpdateModificationRequest(identifier, time));
        } catch (final Exception ex) {
            throw new TrellisRuntimeException("Could not update data for " + identifier, ex);
        }
    }

    @Override
    public Set<Node> supportedInteractionModels() {
        return supportedIxnModels;
    }

    /**
     * Build an RDF connection from a location value.
     *
     * @implNote A null value will create an in-memory RDF store, a file path will create
     *           a TDB2 RDF store, and a URL will use a remote triplestore.
     * @param location the location of the RDF
     * @return a connection to the RDF store
     */
    public static RDFConnection buildRDFConnection(final String location) {
        if (location != null) {
            if (location.startsWith("http://") || location.startsWith("https://")) {
                // Remote
                LOGGER.info("Using remote Triplestore for persistence at {}", location);
                return service(location).build();
            }
            // TDB2
            LOGGER.info("Using local TDB2 database at {}", location);
            return RDFConnection.connect(wrap(connectDatasetGraph(location)));
        }
        // in-memory
        LOGGER.info("Using an in-memory dataset for resources");
        return RDFConnection.connect(createTxnMem());
    }

    /**
     * Alias{@link org.apache.jena.graph.Triple#create(Node, Node, Node)} to
     * avoid collision with {@link ResourceService#create(Metadata, DatasetGraph)}.
     *
     * @param subj the subject
     * @param pred the predicate
     * @param obj the object
     * @return a {@link org.apache.jena.graph.Triple}
     */
    static org.apache.jena.graph.Triple triple(final Node subj, final Node pred, final Node obj) {
        return org.apache.jena.graph.Triple.create(subj, pred, obj);
    }

    /*
     * Build a map suitable for extension graphs from a config string.
     * @param extensions the config value
     * @return the formatted map
     */
    static Map<String, Node> buildExtensionMap(final String extensions) {
        return stream(extensions.split(",")).map(item -> item.split("=")).filter(kv -> kv.length == 2)
            .filter(kv -> !kv[0].trim().isEmpty() && !kv[1].trim().isEmpty())
            .collect(toMap(kv -> kv[0].trim(), kv -> createIRI(kv[1].trim())));
    }
}

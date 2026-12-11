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
package org.trellisldp.jena;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toList;
import static org.apache.commons.rdf.api.RDFSyntax.NTRIPLES;
import static org.apache.commons.rdf.api.RDFSyntax.RDFA;
import static org.apache.commons.rdf.api.RDFSyntax.TURTLE;
import static org.apache.jena.graph.GraphMemFactory.createDefaultGraph;
import static org.apache.jena.riot.Lang.JSONLD;
import static org.apache.jena.riot.system.StreamRDFWriter.defaultSerialization;
import static org.apache.jena.riot.system.StreamRDFWriter.getWriterStream;
import static org.apache.jena.update.UpdateAction.execute;
import static org.apache.jena.update.UpdateFactory.create;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.Syntax.SPARQL_UPDATE;
import static org.trellisldp.vocabulary.JSONLD.compacted;
import static org.trellisldp.vocabulary.JSONLD.expanded;
import static org.trellisldp.vocabulary.JSONLD.flattened;
import static org.trellisldp.vocabulary.JSONLD.getNamespace;

import com.apicatalog.jsonld.JsonLd;
import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.JsonLdOptions;
import com.apicatalog.jsonld.document.JsonDocument;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonStructure;
import jakarta.json.JsonWriter;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.io.Writer;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.*;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.commons.rdf.api.Graph;
import org.apache.commons.rdf.api.IRI;
import org.apache.commons.rdf.api.RDFSyntax;
import org.apache.commons.rdf.api.Triple;
import org.apache.jena.atlas.AtlasException;
import org.apache.jena.atlas.web.HttpException;
import org.apache.jena.atlas.web.TypedInputStream;
import org.apache.jena.commonsrdf.JenaCommonsRDF;
import org.apache.jena.graph.Node;
import org.apache.jena.http.HttpOp;
import org.apache.jena.query.QueryParseException;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RiotException;
import org.apache.jena.riot.system.StreamRDF;
import org.apache.jena.riot.system.jsonld.JenaToTitanium;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.update.UpdateException;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.XSD;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.CacheService;
import org.trellisldp.api.CacheService.TrellisProfileCache;
import org.trellisldp.api.IOService;
import org.trellisldp.api.NamespaceService;
import org.trellisldp.api.NoopNamespaceService;
import org.trellisldp.api.RDFaWriterService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.Trellis;

/**
 * An IOService implemented using Jena.
 *
 * @author acoburn
 */
@ApplicationScoped
public class JenaIOService implements IOService {

    /** The configuration key listing valid JSON-LD profile documents. */
    public static final String CONFIG_IO_JSONLD_PROFILES = "trellis.jena.jsonld-profiles";

    /** The configuration key listing valid JSON-LD profile domains. */
    public static final String CONFIG_IO_JSONLD_DOMAINS = "trellis.jena.jsonld-domains";

    /** The configuration key controling whether to use relative IRIs for Turtle serializations. */
    public static final String CONFIG_IO_RELATIVE_IRIS = "trellis.jena.relative-iris";

    private static final Logger LOGGER = getLogger(JenaIOService.class);
    private static final String JSONLD_CONTEXT = "@context";
    private static final String JSONLD_ID = "@id";
    private static final String JSONLD_TYPE = "@type";
    private static final String JSONLD_GRAPH = "@graph";

    private final List<RDFSyntax> readable = List.of(TURTLE, RDFSyntax.JSONLD, NTRIPLES, RDFA);
    private final List<RDFSyntax> writable = List.of(TURTLE, RDFSyntax.JSONLD, NTRIPLES);
    private final List<RDFSyntax> updatable = List.of(SPARQL_UPDATE);

    private Set<String> allowedContexts;
    private Set<String> allowedContextDomains;
    private boolean relativeIRIs;

    @Inject
    NamespaceService namespaceService;

    @Inject
    RDFaWriterService htmlSerializer;

    @Inject
    @TrellisProfileCache
    CacheService<String, String> cache;

    @Inject
    @ConfigProperty(name = CONFIG_IO_JSONLD_DOMAINS)
    Optional<String[]> allowedDomainsConfig;

    @Inject
    @ConfigProperty(name = CONFIG_IO_JSONLD_PROFILES)
    Optional<String[]> allowedContextsConfig;

    @Inject
    @ConfigProperty(name = CONFIG_IO_RELATIVE_IRIS)
    Optional<Boolean> relativeIriConfig;

    @PostConstruct
    void init() {
        allowedContexts = allowedContextsConfig.map(Set::of).orElseGet(Collections::emptySet);
        allowedContextDomains = allowedDomainsConfig.map(Set::of).orElseGet(Collections::emptySet);
        relativeIRIs = relativeIriConfig.orElse(Boolean.FALSE);

        LOGGER.info("Using Jena IO Service");
    }

    /**
     * Create a new Jena-based IOService.
     * @return an IOService instance
     */
    public static IOService newJenaIOService() {
        final JenaIOService svc = new JenaIOService();
        svc.cache = new NoopProfileCache();
        svc.namespaceService = new NoopNamespaceService();
        svc.allowedDomainsConfig = Optional.empty();
        svc.allowedContextsConfig = Optional.empty();
        svc.relativeIriConfig = Optional.empty();
        svc.init();
        return svc;
    }

    @Override
    public List<RDFSyntax> supportedReadSyntaxes() {
        if (htmlSerializer != null) {
            return readable;
        }
        return readable.stream().filter(format -> !RDFA.equals(format)).collect(toList());
    }

    @Override
    public List<RDFSyntax> supportedWriteSyntaxes() {
        return writable;
    }

    @Override
    public List<RDFSyntax> supportedUpdateSyntaxes() {
        return updatable;
    }

    @Override
    public void write(final Stream<Triple> triples, final OutputStream output, final RDFSyntax syntax,
            final String baseUrl, final IRI... profiles) {
        requireNonNull(triples, "The triples stream may not be null!");
        requireNonNull(output, "The output stream may not be null!");
        requireNonNull(syntax, "The RDF syntax value may not be null!");

        try {
            if (RDFA.equals(syntax)) {
                writeHTML(triples, output, baseUrl);
            } else {
                final Lang lang = JenaCommonsRDF.toJena(syntax).orElseThrow(() ->
                        new TrellisRuntimeException("Invalid content type: " + syntax.mediaType()));

                final RDFFormat format = defaultSerialization(lang);

                if (format != null) {
                    LOGGER.debug("Writing stream-based RDF: {}", format);
                    final StreamRDF stream = getWriterStream(output, format, null);
                    stream.start();
                    namespaceService.getNamespaces().forEach(stream::prefix);
                    if (shouldUseRelativeIRIs(relativeIRIs, profiles)) {
                        stream.base(baseUrl);
                    }
                    triples.map(JenaCommonsRDF::toJena).forEachOrdered(stream::triple);
                    stream.finish();
                } else {
                    LOGGER.debug("Writing buffered RDF: {}", lang);
                    final org.apache.jena.graph.Graph graph = createDefaultGraph();
                    graph.getPrefixMapping().setNsPrefixes(namespaceService.getNamespaces());
                    triples.map(JenaCommonsRDF::toJena).forEachOrdered(graph::add);
                    if (JSONLD.equals(lang)) {
                        writeJsonLd(output, graph, profiles);
                    } else {
                        RDFDataMgr.write(output, graph, lang);
                    }
                }
            }
        } catch (final AtlasException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    @Override
    public Stream<Triple> read(final InputStream input, final RDFSyntax syntax, final String base) {
        requireNonNull(input, "The input stream may not be null!");
        requireNonNull(syntax, "The syntax value may not be null!");

        try {
            final org.apache.jena.graph.Graph graph = createDefaultGraph();
            final Lang lang = JenaCommonsRDF.toJena(syntax).orElseThrow(() ->
                    new TrellisRuntimeException("Unsupported RDF Syntax: " + syntax.mediaType()));

            RDFParser.source(input).lang(lang).base(base).parse(graph);

            // Check the graph for any new namespace definitions
            final Set<String> namespaces = new HashSet<>(namespaceService.getNamespaces().values());
            graph.getPrefixMapping().getNsPrefixMap().forEach((prefix, namespace) -> {
                if (shouldAddNamespace(namespaces, namespace, base)) {
                    LOGGER.debug("Setting prefix ({}) for namespace {}", prefix, namespace);
                    namespaceService.setPrefix(prefix, namespace);
                }
            });
            return JenaCommonsRDF.fromJena(graph).stream().map(Triple.class::cast);
        } catch (final RiotException | AtlasException | IllegalArgumentException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    @Override
    public void update(final Graph graph, final String update, final RDFSyntax syntax, final String base) {
        requireNonNull(graph, "The input graph may not be null");
        requireNonNull(update, "The update command may not be null");
        requireNonNull(syntax, "The RDF syntax may not be null");
        if (!SPARQL_UPDATE.equals(syntax)) {
            throw new TrellisRuntimeException("The syntax " + syntax + " is not supported for updates.");
        }

        try {
            final org.apache.jena.graph.Graph g = JenaCommonsRDF.toJena(graph);
            execute(create(update, base), g);
        } catch (final UpdateException | QueryParseException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    private void writeHTML(final Stream<Triple> triples, final OutputStream output, final String context) {
        if (htmlSerializer != null) {
            htmlSerializer.write(triples, output, context);
        } else {
            write(triples, output, TURTLE, context);
        }
    }

    private void writeJsonLd(final OutputStream output, final org.apache.jena.graph.Graph graph,
            final IRI... profiles) {
        try {
            final JsonStructure expandedJson = JenaToTitanium.convert(DatasetGraphFactory.wrap(graph),
                    new JsonLdOptions());
            final JsonDocument expandedDoc = JsonDocument.of(expandedJson);
            final String profile = getCustomJsonLdProfile(profiles);
            final JsonObject customContext = profile != null ? fetchJsonLdContext(profile) : null;

            final JsonStructure result;
            if (customContext != null) {
                LOGGER.debug("Compacting JSON-LD with custom profile: {}", profile);
                // Compact with the profile's context, then refer to that context by IRI rather than inline
                final JsonObject compactedJson = JsonLd.compact(expandedDoc, JsonDocument.of(customContext)).get();
                result = Json.createObjectBuilder(compactedJson).add(JSONLD_CONTEXT, profile).build();
            } else {
                final IRI form = mergeProfiles(profiles);
                if (expanded.equals(form)) {
                    result = expandedJson;
                } else if (flattened.equals(form)) {
                    final JsonDocument ctx = JsonDocument.of(createJsonLdContext(graph));
                    result = ensureGraph(JsonLd.flatten(expandedDoc).context(ctx).get());
                } else {
                    final JsonDocument ctx = JsonDocument.of(createJsonLdContext(graph));
                    result = JsonLd.compact(expandedDoc, ctx).get();
                }
            }
            writeJson(output, result);
        } catch (final JsonLdError | JsonException ex) {
            throw new TrellisRuntimeException("Error serializing JSON-LD", ex);
        }
    }

    private JsonObject fetchJsonLdContext(final String profile) {
        final String c = cache.get(profile, p -> {
            try (final TypedInputStream res = HttpOp.httpGet(profile)) {
                return IOUtils.toString(res.getInputStream(), UTF_8);
            } catch (final IOException | HttpException ex) {
                LOGGER.warn("Error fetching profile {}: {}", p, ex.getMessage());
                return null;
            }
        });
        if (c != null) {
            try (final var reader = Json.createReader(new StringReader(c))) {
                final JsonStructure context = reader.read();
                if (context instanceof JsonObject && ((JsonObject) context).containsKey(JSONLD_CONTEXT)) {
                    return (JsonObject) context;
                }
                LOGGER.warn("JSON-LD profile {} does not contain a @context", profile);
            } catch (final JsonException ex) {
                LOGGER.warn("Error parsing JSON-LD profile {}: {}", profile, ex.getMessage());
            }
        }
        return null;
    }

    private static void writeJson(final OutputStream output, final JsonStructure json) {
        // Do not close the underlying output stream: that is the caller's responsibility
        try (final Writer writer = new OutputStreamWriter(CloseShieldOutputStream.wrap(output), UTF_8);
                final JsonWriter jsonWriter = Json.createWriter(writer)) {
            jsonWriter.write(json);
        } catch (final IOException ex) {
            throw new TrellisRuntimeException("Error writing JSON-LD", ex);
        }
    }

    /**
     * Flattened JSON-LD output is always expressed with a top-level @graph, even for a single node.
     */
    private static JsonStructure ensureGraph(final JsonStructure json) {
        if (json instanceof JsonObject && !((JsonObject) json).containsKey(JSONLD_GRAPH)) {
            final JsonObject obj = (JsonObject) json;
            final JsonObjectBuilder node = Json.createObjectBuilder(obj).remove(JSONLD_CONTEXT);
            final JsonObjectBuilder wrapped = Json.createObjectBuilder();
            if (obj.containsKey(JSONLD_CONTEXT)) {
                wrapped.add(JSONLD_CONTEXT, obj.get(JSONLD_CONTEXT));
            }
            return wrapped.add(JSONLD_GRAPH, Json.createArrayBuilder().add(node)).build();
        }
        return json;
    }

    /**
     * Build a JSON-LD context from the properties in the graph and the graph's prefixes.
     *
     * <p>Each property, other than rdf:type, is given a term named after its local name, unless two
     * properties share a local name. Prefix definitions are added for each namespace.
     */
    static JsonObject createJsonLdContext(final org.apache.jena.graph.Graph graph) {
        final Map<String, JsonObject> terms = new LinkedHashMap<>();
        final Set<String> duplicates = new HashSet<>();
        graph.find().forEachRemaining(triple -> {
            final Node p = triple.getPredicate();
            final Node o = triple.getObject();
            final String term = p.getLocalName();
            if (RDF.type.asNode().equals(p) || term == null || term.isEmpty() || duplicates.contains(term)) {
                return;
            }
            final JsonObject existing = terms.get(term);
            if (existing != null) {
                if (!existing.getString(JSONLD_ID).equals(p.getURI())) {
                    // Two properties share a local name: use neither as a term
                    terms.remove(term);
                    duplicates.add(term);
                }
                return;
            }
            final JsonObjectBuilder definition = Json.createObjectBuilder().add(JSONLD_ID, p.getURI());
            if (o.isURI() || o.isBlank()) {
                definition.add(JSONLD_TYPE, JSONLD_ID);
            } else if (o.isLiteral() && o.getLiteralLanguage().isEmpty()
                    && !XSD.xstring.getURI().equals(o.getLiteralDatatypeURI())) {
                definition.add(JSONLD_TYPE, o.getLiteralDatatypeURI());
            }
            terms.put(term, definition.build());
        });

        final JsonObjectBuilder context = Json.createObjectBuilder();
        terms.forEach(context::add);
        graph.getPrefixMapping().getNsPrefixMap().forEach((prefix, namespace) -> {
            if (!prefix.isEmpty() && !terms.containsKey(prefix)) {
                context.add(prefix, namespace);
            }
        });
        return Json.createObjectBuilder().add(JSONLD_CONTEXT, context).build();
    }

    private String getCustomJsonLdProfile(final IRI... profiles) {
        for (final IRI p : profiles) {
            final String profile = p.getIRIString();
            if (!profile.startsWith(getNamespace())) {
                if (allowedContexts.contains(profile)) {
                    return profile;
                }
                for (final String domain : allowedContextDomains) {
                    if (profile.startsWith(domain)) {
                        return profile;
                    }
                }
            }
        }
        return null;
    }

    static IRI mergeProfiles(final IRI... profiles) {
        for (final IRI uri : profiles) {
            if (flattened.equals(uri)) {
                return flattened;
            } else if (compacted.equals(uri)) {
                return compacted;
            } else if (expanded.equals(uri)) {
                return expanded;
            }
        }
        return compacted;
    }

    static boolean shouldAddNamespace(final Set<String> namespaces, final String namespace, final String base) {
        if (!namespaces.contains(namespace) && base != null) {
            try {
                final URL url1 = new URL(namespace);
                final URL url2 = new URL(base);
                return !url1.getProtocol().equals(url2.getProtocol()) ||
                    !url1.getHost().equals(url2.getHost()) ||
                    url1.getPort() != url2.getPort();
            } catch (final MalformedURLException ex) {
                LOGGER.debug("Skipping malformed URL: {}", ex.getMessage());
            }
        }
        return false;
    }

    static boolean shouldUseRelativeIRIs(final boolean defaultValue, final IRI... profiles) {
        for (final IRI profile : profiles) {
            if (Trellis.SerializationRelative.equals(profile)) {
                return true;
            } else if (Trellis.SerializationAbsolute.equals(profile)) {
                return false;
            }
        }
        return defaultValue;
    }
}

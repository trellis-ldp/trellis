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
import static org.apache.jena.graph.GraphMemFactory.createDefaultGraph;
import static org.apache.jena.riot.Lang.JSONLD;
import static org.apache.jena.riot.Lang.NTRIPLES;
import static org.apache.jena.riot.Lang.TURTLE;
import static org.apache.jena.riot.system.StreamRDFWriter.defaultSerialization;
import static org.apache.jena.riot.system.StreamRDFWriter.getWriterStream;
import static org.apache.jena.sparql.exec.UpdateExec.dataset;
import static org.apache.jena.update.UpdateFactory.create;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.Syntax.SPARQL_UPDATE;
import static org.trellisldp.vocabulary.JSONLD.compacted;
import static org.trellisldp.vocabulary.JSONLD.expanded;
import static org.trellisldp.vocabulary.JSONLD.flattened;

import com.apicatalog.jsonld.JsonLd;
import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.JsonLdErrorCode;
import com.apicatalog.jsonld.JsonLdOptions;
import com.apicatalog.jsonld.document.JsonDocument;
import com.apicatalog.jsonld.loader.DocumentLoader;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.json.JsonStructure;
import jakarta.json.JsonWriter;

import java.io.ByteArrayInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.*;
import java.util.stream.Stream;

import org.apache.jena.atlas.AtlasException;
import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.query.ARQ;
import org.apache.jena.query.QueryException;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.riot.RDFFormat;
import org.apache.jena.riot.RDFLanguages;
import org.apache.jena.riot.RDFParser;
import org.apache.jena.riot.RiotException;
import org.apache.jena.riot.system.StreamRDF;
import org.apache.jena.riot.system.jsonld.JenaToTitanium;
import org.apache.jena.riot.system.jsonld.TitaniumJsonLdOptions;
import org.apache.jena.shared.PrefixMapping;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.modify.request.UpdateLoad;
import org.apache.jena.update.UpdateException;
import org.apache.jena.update.UpdateRequest;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.IOService;
import org.trellisldp.api.NamespaceService;
import org.trellisldp.api.NoopNamespaceService;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.Trellis;

/**
 * An IOService implemented using Jena.
 *
 * @author acoburn
 */
@ApplicationScoped
public class JenaIOService implements IOService {

    /** The configuration key controling whether to use relative IRIs for Turtle serializations. */
    public static final String CONFIG_IO_RELATIVE_IRIS = "trellis.jena.relative-iris";

    private static final Logger LOGGER = getLogger(JenaIOService.class);
    private static final String JSONLD_CONTEXT = "@context";
    private static final String JSONLD_GRAPH = "@graph";
    private static final String JSONLD_VOCAB = "@vocab";

    /** Remote documents are never loaded: a client must not be able to make the server send requests. */
    private static final DocumentLoader NO_REMOTE_DOCUMENTS = (url, options) -> {
        throw new JsonLdError(JsonLdErrorCode.LOADING_DOCUMENT_FAILED,
                "Remote JSON-LD documents are not supported: " + url);
    };

    private final List<Lang> readable = List.of(TURTLE, JSONLD, NTRIPLES);
    private final List<Lang> writable = List.of(TURTLE, JSONLD, NTRIPLES);
    private final List<Lang> updatable = List.of(SPARQL_UPDATE);

    private boolean relativeIRIs;

    @Inject
    NamespaceService namespaceService;

    @Inject
    @ConfigProperty(name = CONFIG_IO_RELATIVE_IRIS)
    Optional<Boolean> relativeIriConfig;

    @PostConstruct
    void init() {
        relativeIRIs = relativeIriConfig.orElse(Boolean.FALSE);

        LOGGER.info("Using Jena IO Service");
    }

    /**
     * Create a new Jena-based IOService.
     * @return an IOService instance
     */
    public static IOService newJenaIOService() {
        final JenaIOService svc = new JenaIOService();
        svc.namespaceService = new NoopNamespaceService();
        svc.relativeIriConfig = Optional.empty();
        svc.init();
        return svc;
    }

    @Override
    public List<Lang> supportedReadSyntaxes() {
        return readable;
    }

    @Override
    public List<Lang> supportedWriteSyntaxes() {
        return writable;
    }

    @Override
    public List<Lang> supportedUpdateSyntaxes() {
        return updatable;
    }

    @Override
    public void write(final Stream<Triple> triples, final OutputStream output, final Lang syntax,
            final String baseUrl, final Node... profiles) {
        requireNonNull(triples, "The triples stream may not be null!");
        requireNonNull(output, "The output stream may not be null!");
        requireNonNull(syntax, "The RDF syntax value may not be null!");

        try {
            if (!RDFLanguages.isRegistered(syntax)) {
                throw new TrellisRuntimeException("Invalid content type: " + syntax.getHeaderString());
            }

            final RDFFormat format = defaultSerialization(syntax);

            if (format != null) {
                LOGGER.debug("Writing stream-based RDF: {}", format);
                final StreamRDF stream = getWriterStream(output, format, null);
                stream.start();
                namespaceService.getNamespaces().forEach(stream::prefix);
                if (shouldUseRelativeIRIs(relativeIRIs, profiles)) {
                    stream.base(baseUrl);
                }
                triples.forEachOrdered(stream::triple);
                stream.finish();
            } else {
                LOGGER.debug("Writing buffered RDF: {}", syntax);
                final Graph graph = createDefaultGraph();
                graph.getPrefixMapping().setNsPrefixes(namespaceService.getNamespaces());
                triples.forEachOrdered(graph::add);
                if (JSONLD.equals(syntax)) {
                    writeJsonLd(output, graph, profiles);
                } else {
                    RDFDataMgr.write(output, graph, syntax);
                }
            }
        } catch (final AtlasException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    @Override
    public Stream<Triple> read(final InputStream input, final Lang syntax, final String base) {
        requireNonNull(input, "The input stream may not be null!");
        requireNonNull(syntax, "The syntax value may not be null!");

        try {
            final Graph graph = createDefaultGraph();
            if (!RDFLanguages.isRegistered(syntax)) {
                throw new TrellisRuntimeException("Unsupported RDF Syntax: " + syntax.getHeaderString());
            }

            if (JSONLD.equals(syntax)) {
                // Read the entity once, so that it can be checked before it is parsed as RDF
                final byte[] entity = input.readAllBytes();
                try (final JsonReader reader = Json.createReader(new ByteArrayInputStream(entity))) {
                    JsonLdInputValidator.validate(reader.readValue());
                }
                RDFParser.source(new ByteArrayInputStream(entity)).lang(syntax).base(base)
                    .set(TitaniumJsonLdOptions.JSONLD_OPTIONS, new JsonLdOptions(NO_REMOTE_DOCUMENTS)).parse(graph);
            } else {
                RDFParser.source(input).lang(syntax).base(base).parse(graph);
            }

            // Check the graph for any new namespace definitions
            final Set<String> namespaces = new HashSet<>(namespaceService.getNamespaces().values());
            graph.getPrefixMapping().getNsPrefixMap().forEach((prefix, namespace) -> {
                if (shouldAddNamespace(namespaces, namespace, base)) {
                    LOGGER.debug("Setting prefix ({}) for namespace {}", prefix, namespace);
                    namespaceService.setPrefix(prefix, namespace);
                }
            });
            return graph.stream();
        } catch (final RiotException | AtlasException | IllegalArgumentException | JsonException ex) {
            throw new TrellisRuntimeException(ex);
        } catch (final IOException ex) {
            throw new TrellisRuntimeException("Error reading RDF input", ex);
        }
    }

    @Override
    public void update(final Graph graph, final String update, final Lang syntax, final String base) {
        requireNonNull(graph, "The input graph may not be null");
        requireNonNull(update, "The update command may not be null");
        requireNonNull(syntax, "The RDF syntax may not be null");
        if (!SPARQL_UPDATE.equals(syntax)) {
            throw new TrellisRuntimeException("The syntax " + syntax + " is not supported for updates.");
        }

        try {
            final UpdateRequest request = create(update, base);
            // A client must not be able to make the server read files or send requests
            if (request.getOperations().stream().anyMatch(UpdateLoad.class::isInstance)) {
                throw new TrellisRuntimeException("The LOAD operation is not supported");
            }
            dataset(graph).update(request).set(ARQ.httpServiceAllowed, false).execute();
        } catch (final UpdateException | QueryException ex) {
            throw new TrellisRuntimeException(ex);
        }
    }

    private void writeJsonLd(final OutputStream output, final Graph graph,
            final Node... profiles) {
        try {
            final JsonArray expandedJson = JenaToTitanium.convert(DatasetGraphFactory.wrap(graph),
                    new JsonLdOptions());
            final JsonDocument expandedDoc = JsonDocument.of(expandedJson);
            final Node form = mergeProfiles(profiles);

            final JsonStructure result;
            if (expanded.equals(form)) {
                result = expandedJson;
            } else {
                final JsonDocument context = JsonDocument.of(createJsonLdContext(graph.getPrefixMapping()));
                if (flattened.equals(form)) {
                    result = ensureGraph(JsonLd.flatten(expandedDoc).context(context).get());
                } else {
                    result = JsonLd.compact(expandedDoc, context).get();
                }
            }
            writeJson(output, result);
        } catch (final JsonLdError | JsonException ex) {
            throw new TrellisRuntimeException("Error serializing JSON-LD", ex);
        }
    }

    private static void writeJson(final OutputStream output, final JsonStructure json) {
        try (final JsonWriter writer = Json.createWriter(new OutputStreamWriter(new CloseShieldOutputStream(output),
                UTF_8))) {
            writer.write(json);
        }
    }

    /**
     * An output stream that flushes, but does not close, the underlying stream: closing it is the caller's
     * responsibility.
     */
    private static final class CloseShieldOutputStream extends FilterOutputStream {
        CloseShieldOutputStream(final OutputStream output) {
            super(output);
        }

        @Override
        public void write(final byte[] bytes, final int offset, final int length) throws IOException {
            out.write(bytes, offset, length);
        }

        @Override
        public void close() throws IOException {
            flush();
        }
    }

    /**
     * Express flattened JSON-LD with a top-level @graph, even when it describes a single node.
     */
    private static JsonStructure ensureGraph(final JsonStructure json) {
        if (json instanceof JsonObject obj && !obj.containsKey(JSONLD_GRAPH)) {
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
     * Build a JSON-LD context from namespace prefixes, as Jena's own JSON-LD writer does.
     *
     * <p>The empty prefix, if defined, becomes the default vocabulary.
     */
    static JsonObject createJsonLdContext(final PrefixMapping prefixes) {
        final JsonObjectBuilder context = Json.createObjectBuilder();
        prefixes.getNsPrefixMap().forEach((prefix, namespace) ->
                context.add(prefix.isEmpty() ? JSONLD_VOCAB : prefix, namespace));
        return Json.createObjectBuilder().add(JSONLD_CONTEXT, context).build();
    }

    static Node mergeProfiles(final Node... profiles) {
        for (final Node uri : profiles) {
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
                final URL url1 = URI.create(namespace).toURL();
                final URL url2 = URI.create(base).toURL();
                return !url1.getProtocol().equals(url2.getProtocol()) ||
                    !url1.getHost().equals(url2.getHost()) ||
                    url1.getPort() != url2.getPort();
            } catch (final MalformedURLException | IllegalArgumentException ex) {
                LOGGER.debug("Skipping malformed URL: {}", ex.getMessage());
            }
        }
        return false;
    }

    static boolean shouldUseRelativeIRIs(final boolean defaultValue, final Node... profiles) {
        for (final Node profile : profiles) {
            if (Trellis.SerializationRelative.equals(profile)) {
                return true;
            } else if (Trellis.SerializationAbsolute.equals(profile)) {
                return false;
            }
        }
        return defaultValue;
    }
}

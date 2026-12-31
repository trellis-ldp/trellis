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

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_ABSENT;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE;
import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static java.util.Comparator.comparing;
import static java.util.stream.Collectors.collectingAndThen;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static org.apache.jena.datatypes.xsd.XSDDatatype.XSDdateTime;
import static org.apache.jena.datatypes.xsd.XSDDatatype.XSDinteger;
import static org.apache.jena.datatypes.xsd.XSDDatatype.XSDnonNegativeInteger;
import static org.apache.jena.datatypes.xsd.XSDDatatype.XSDstring;
import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.riot.Lang.JSONLD;
import static org.trellisldp.http.impl.HttpUtils.isContainer;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import jakarta.ws.rs.NotAcceptableException;
import jakarta.ws.rs.core.MediaType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.vocabulary.RDF;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.IOService;
import org.trellisldp.vocabulary.DC;
import org.trellisldp.vocabulary.LDP;

/**
 * One page of a container listing, in the form that LWS defines.
 *
 * <p>The JSON document is JSON-LD, but its structure is always the same, so it is written directly as JSON. The other
 * RDF syntaxes have the triples that the JSON-LD context gives for that document.
 *
 * @param context the JSON-LD context
 * @param id the URL of the container
 * @param type the type of the container
 * @param totalItems the number of members on all of the pages
 * @param items the members on this page
 * @see <a href="https://w3c.github.io/lws-protocol/lws10-core/#container-representation">Container Representation</a>
 */
@JsonPropertyOrder({"@context", "id", "type", "totalItems", "items"})
record ContainerListing(@JsonProperty("@context") String context, String id, String type, long totalItems,
        List<Item> items) {

    private static final MediaType JSON_LD = new MediaType("application", "ld+json");
    private static final String CONTAINER = "Container";
    private static final Node LWS_DATA_RESOURCE = createURI(ResourceTypes.LWS_DATA_RESOURCE);
    private static final Node LWS_REPRESENTATIONS = createURI("https://www.w3.org/ns/lws#representations");
    private static final Node LWS_TOTAL_ITEMS = createURI("https://www.w3.org/ns/lws#totalItems");
    private static final Node DCAT_BYTE_SIZE = createURI("http://www.w3.org/ns/dcat#byteSize");
    private static final Node DCAT_MEDIA_TYPE = createURI("http://www.w3.org/ns/dcat#mediaType");
    private static final String MEDIA_TYPES = "https://www.iana.org/assignments/media-types/";

    // The names that can be registered as media types, except for "^", which is not valid in a URI
    private static final Pattern MEDIA_TYPE_NAME = Pattern.compile("[\\w!#$&.+-]+/[\\w!#$&.+-]+");

    /**
     * A member of the container.
     *
     * @param id the URL of the member
     * @param type the type of the member
     * @param representations the available representations, or empty if the member is a container
     * @param modified the modification date
     * @param properties the exposed properties
     */
    @JsonInclude(NON_ABSENT)
    @JsonPropertyOrder({"id", "type", "representations", "modified"})
    record Item(String id, String type, Optional<List<Representation>> representations, String modified,
            @JsonIgnore List<ExposedProperties.Property> properties) {

        static Item from(final ContainerMember member, final String url,
                final List<ExposedProperties.Property> properties) {
            final String modified = member.modified().toString();
            if (isContainer(member.interactionModel())) {
                return new Item(url, CONTAINER, Optional.empty(), modified, properties);
            }
            return new Item(url, "DataResource",
                    Optional.of(member.binary().map(Representation::from).stream().toList()), modified, properties);
        }

        /**
         * Get the exposed properties as JSON-LD.
         *
         * @return the value of each property, or a list if there are several values, by the IRI of the property
         */
        @JsonAnyGetter
        Map<String, Object> jsonProperties() {
            return properties.stream().collect(groupingBy(property -> property.predicate().getURI(),
                        LinkedHashMap::new, mapping(property -> toJson(property.value()),
                            collectingAndThen(toList(), values -> values.size() == 1 ? values.get(0) : values))));
        }

        private static Object toJson(final Node value) {
            if (value.isURI()) {
                return Map.of("@id", value.getURI());
            } else if (XSDstring.equals(value.getLiteralDatatype())) {
                return value.getLiteralLexicalForm();
            }
            final String language = value.getLiteralLanguage();
            final Map<String, String> literal = new LinkedHashMap<>();
            literal.put("@value", value.getLiteralLexicalForm());
            literal.put(language.isEmpty() ? "@type" : "@language",
                    language.isEmpty() ? value.getLiteralDatatypeURI() : language);
            return literal;
        }
    }

    /**
     * A representation of a member.
     *
     * @param format the media type, without parameters, because in RDF it is a URI from the IANA registry
     * @param size the size in bytes, if it was recorded
     */
    @JsonInclude(NON_ABSENT)
    @JsonPropertyOrder({"format", "size"})
    record Representation(String format, Optional<Long> size) {

        static Representation from(final BinaryMetadata binary) {
            final String format = binary.getMimeType().map(type -> type.split(";", 2)[0].strip())
                .filter(MEDIA_TYPE_NAME.asMatchPredicate()).orElse(APPLICATION_OCTET_STREAM);
            return new Representation(format, binary.getSize());
        }
    }

    /**
     * Create a listing.
     *
     * @param container the URL of the container
     * @param totalItems the number of members on all of the pages
     * @param members the members on this page
     * @param properties the exposed properties of the members, by the identifier of the member
     * @param urls gets the URL of a member from its identifier
     * @return the listing
     */
    static ContainerListing from(final String container, final long totalItems, final List<ContainerMember> members,
            final Map<Node, List<ExposedProperties.Property>> properties, final Function<Node, String> urls) {
        return new ContainerListing(Json.LWS_CONTEXT, container, CONTAINER, totalItems, members.stream()
                .map(member -> Item.from(member, urls.apply(member.identifier()),
                        properties.getOrDefault(member.identifier(), List.of()))).toList());
    }

    /**
     * Get the media type of the listing.
     *
     * <p>JSON-LD is the default, for a client that accepts any type.
     *
     * @param ioService the I/O service
     * @param acceptableTypes the types that the client accepts, in order of preference
     * @return the media type. Every type except plain JSON has the LWS profile
     * @throws NotAcceptableException if the client does not accept any of the available types
     */
    static MediaType getMediaType(final IOService ioService, final List<MediaType> acceptableTypes) {
        final List<MediaType> available = Stream.concat(
                ioService.supportedReadSyntaxes().stream().sorted(comparing(syntax -> !JSONLD.equals(syntax)))
                    .map(syntax -> MediaType.valueOf(syntax.getHeaderString()))
                    .map(type -> new MediaType(type.getType(), type.getSubtype(),
                            Map.of("profile", Json.LWS_CONTEXT))),
                Stream.of(APPLICATION_JSON_TYPE)).toList();
        return acceptableTypes.stream().flatMap(type -> available.stream().filter(type::isCompatible)).findFirst()
            .orElseThrow(NotAcceptableException::new);
    }

    /**
     * Check whether a media type is for the JSON document.
     *
     * @param type the media type of the listing
     * @return true for JSON and JSON-LD; false for the other RDF syntaxes
     */
    static boolean isJson(final MediaType type) {
        return JSON_LD.isCompatible(type) || APPLICATION_JSON_TYPE.isCompatible(type);
    }

    /**
     * Get the listing as RDF.
     *
     * @return the same triples as in the JSON-LD document
     */
    List<Triple> triples() {
        final List<Triple> triples = new ArrayList<>();
        final Node container = createURI(id);
        triples.add(Triple.create(container, RDF.type.asNode(), LDP.BasicContainer));
        triples.add(Triple.create(container, LWS_TOTAL_ITEMS,
                    createLiteralDT(Long.toString(totalItems), XSDinteger)));
        items.forEach(item -> addItem(triples, container, item));
        return triples;
    }

    private static void addItem(final List<Triple> triples, final Node container, final Item item) {
        final Node member = createURI(item.id());
        triples.add(Triple.create(container, LDP.contains, member));
        triples.add(Triple.create(member, RDF.type.asNode(),
                    CONTAINER.equals(item.type()) ? LDP.BasicContainer : LWS_DATA_RESOURCE));
        triples.add(Triple.create(member, DC.modified, createLiteralDT(item.modified(), XSDdateTime)));
        item.properties().forEach(property ->
                triples.add(Triple.create(member, property.predicate(), property.value())));
        item.representations().orElseGet(List::of).forEach(representation -> {
            // The label is always the same, so that the same listing has the same content
            final Node node = createBlankNode("r" + triples.size());
            triples.add(Triple.create(member, LWS_REPRESENTATIONS, node));
            triples.add(Triple.create(node, DCAT_MEDIA_TYPE, createURI(MEDIA_TYPES + representation.format())));
            representation.size().ifPresent(size ->
                    triples.add(Triple.create(node, DCAT_BYTE_SIZE,
                            createLiteralDT(size.toString(), XSDnonNegativeInteger))));
        });
    }
}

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
package org.trellisldp.http;

import static java.time.ZonedDateTime.parse;
import static java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.http.HttpConstants.DATETIME;
import static org.trellisldp.http.HttpConstants.FROM;
import static org.trellisldp.http.HttpConstants.MEMENTO;
import static org.trellisldp.http.HttpConstants.UNTIL;

import jakarta.enterprise.inject.Alternative;
import jakarta.ws.rs.core.Link;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.trellisldp.vocabulary.Memento;
import org.trellisldp.vocabulary.Time;

/**
 * A default TimemapGenerator.
 */
@Alternative
public class DefaultTimemapGenerator implements TimemapGenerator {

    private static final String TIME_IRI_PREFIX = "http://reference.data.gov.uk/id/gregorian-instant/";

    @Override
    public Stream<Triple> asRdf(final String identifier, final List<Link> mementos) {
        final Node originalResource = createIRI(identifier);
        final List<Triple> descriptions = new ArrayList<>();

        descriptions.add(Triple.create(originalResource, type, Memento.OriginalResource));
        descriptions.add(Triple.create(originalResource, type, Memento.TimeGate));
        descriptions.add(Triple.create(originalResource, Memento.timegate, originalResource));
        descriptions.add(Triple.create(originalResource, Memento.timemap,
                    createIRI(identifier + "?ext=timemap")));

        mementos.stream().filter(link -> link.getRels().contains(MEMENTO))
             .map(link -> Triple.create(originalResource, Memento.memento, createIRI(link.getUri().toString())))
             .forEach(descriptions::add);

        return Stream.concat(descriptions.stream(),
                mementos.stream().flatMap(DefaultTimemapGenerator::buildTriplesFromLink));
    }

    static Stream<Triple> buildTriplesFromLink(final Link link) {
        final String linkUri = link.getUri().toString();
        final Node iri = createIRI(linkUri);
        final Stream.Builder<Triple> buffer = Stream.builder();

        // TimeMap triples
        if (link.getParams().containsKey(FROM)) {
            buffer.add(Triple.create(iri, type, Memento.TimeMap));
            buffer.add(Triple.create(iri, Time.hasBeginning, createIRI(TIME_IRI_PREFIX +
                            parse(link.getParams().get(FROM), RFC_1123_DATE_TIME).toString())));
        }
        if (link.getParams().containsKey(UNTIL)) {
            buffer.add(Triple.create(iri, Time.hasEnd, createIRI(TIME_IRI_PREFIX +
                            parse(link.getParams().get(UNTIL), RFC_1123_DATE_TIME).toString())));
        }

        // Memento triples
        if (isMementoLink(link)) {
            final Node original = createIRI(linkUri.split("\\?")[0]);
            final Node timemapUrl = createIRI(linkUri.split("\\?")[0] + "?ext=timemap");
            buffer.add(Triple.create(iri, type, Memento.Memento));
            buffer.add(Triple.create(iri, Memento.original, original));
            buffer.add(Triple.create(iri, Memento.timegate, original));
            buffer.add(Triple.create(iri, Memento.timemap, timemapUrl));
            buffer.add(Triple.create(iri, Time.hasTime, createIRI(TIME_IRI_PREFIX +
                            parse(link.getParams().get(DATETIME), RFC_1123_DATE_TIME).toString())));
            buffer.add(Triple.create(iri, Memento.mementoDatetime, createLiteralDT(parse(
                                link.getParams().get(DATETIME), RFC_1123_DATE_TIME).toString(),
                            XSDDatatype.XSDdateTime)));
        }
        return buffer.build();
    }

    /**
     * Check whether the provided link is to be accepted as a memento link.
     * @param link the link
     * @return true if this is a valid link; false otherwise
     */
    static boolean isMementoLink(final Link link) {
        return link.getRels().contains(MEMENTO) && link.getParams().containsKey(DATETIME);
    }
}

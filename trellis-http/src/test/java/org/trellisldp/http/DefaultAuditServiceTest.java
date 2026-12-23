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

import static java.time.Instant.now;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.stream.Stream;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.Session;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.PROV;
import org.trellisldp.vocabulary.Trellis;

/**
 * @author acoburn
 */
@ExtendWith(MockitoExtension.class)
class DefaultAuditServiceTest {

    private final Instant created = now();
    private final Node subject = createURI("trellis:data/resource");

    @Mock
    private Session mockSession;

    @Test
    void testAuditCreation() {
        when(mockSession.getAgent()).thenReturn(Trellis.AnonymousAgent);
        when(mockSession.getCreated()).thenReturn(created);
        when(mockSession.getDelegatedBy()).thenReturn(of(Trellis.AdministratorAgent));

        final DatasetGraph dataset = DatasetGraphFactory.create();
        final AuditService svc = new DefaultAuditService() {};
        svc.creation(subject, mockSession).forEach(dataset::add);
        assertEquals(dataset.stream().count(), dataset.getGraph(Trellis.PreferAudit).size(),
                "Graph and dataset sizes don't match for creation event!");
        assertTrue(dataset.contains(null, null, type, AS.Create), "as:Create type not in create dataset!");
        assertAll("Event property check", checkEventProperties(dataset));
    }

    @Test
    void testAuditDeletion() {
        when(mockSession.getAgent()).thenReturn(Trellis.AnonymousAgent);
        when(mockSession.getCreated()).thenReturn(created);
        when(mockSession.getDelegatedBy()).thenReturn(of(Trellis.AdministratorAgent));

        final DatasetGraph dataset = DatasetGraphFactory.create();
        final AuditService svc = new DefaultAuditService() {};
        svc.deletion(subject, mockSession).forEach(dataset::add);
        assertEquals(dataset.stream().count(), dataset.getGraph(Trellis.PreferAudit).size(),
                "Graph and dataset sizes don't match for deletion event!");
        assertTrue(dataset.contains(null, null, type, AS.Delete), "as:Delete type not in delete dataset!");
        assertAll("Event property check", checkEventProperties(dataset));
    }

    @Test
    void testAuditUpdate() {
        when(mockSession.getAgent()).thenReturn(Trellis.AnonymousAgent);
        when(mockSession.getCreated()).thenReturn(created);
        when(mockSession.getDelegatedBy()).thenReturn(of(Trellis.AdministratorAgent));

        final DatasetGraph dataset = DatasetGraphFactory.create();
        final AuditService svc = new DefaultAuditService() {};
        svc.update(subject, mockSession).forEach(dataset::add);
        assertEquals(dataset.stream().count(), dataset.getGraph(Trellis.PreferAudit).size());
        assertTrue(dataset.contains(null, null, type, AS.Update));
        assertAll("Event property check", checkEventProperties(dataset));
    }

    private Stream<Executable> checkEventProperties(final DatasetGraph dataset) {
        return Stream.of(
                () -> assertTrue(dataset.contains(null, null, type, PROV.Activity), "missing prov:Activity triple!"),
                () -> assertTrue(dataset.contains(null, subject, PROV.wasGeneratedBy, null),
                                 "missing prov:wasGeneratedBy triple!"),
                () -> assertTrue(dataset.contains(null, null, PROV.wasAssociatedWith, Trellis.AnonymousAgent),
                                 "missing prov:wasAssociatedWith triple!"),
                () -> assertTrue(dataset.contains(null, null, PROV.actedOnBehalfOf, Trellis.AdministratorAgent),
                                 "missing prov:actedOnBehalfOf triple!"),
                () -> assertTrue(dataset.contains(null, null, PROV.atTime,
                        createLiteralDT(created.toString(), XSDDatatype.XSDdateTime)), "missing prov:atTime triple!"),
                () -> assertEquals(6L, dataset.stream().count(), "Incorrect dataset size!"));
    }
}

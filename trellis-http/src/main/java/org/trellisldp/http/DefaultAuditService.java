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

import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.trellisldp.vocabulary.Trellis.PreferAudit;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.List;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.Quad;
import org.trellisldp.api.AuditService;
import org.trellisldp.api.Session;
import org.trellisldp.vocabulary.AS;
import org.trellisldp.vocabulary.PROV;

/**
 * An {@link AuditService} that generates Audit-related {@link Quad}s for
 * various write operations.
 *
 * <p>This class makes use of the {@link PROV} vocabulary and blank {@link Node}
 * objects in a {@code http://www.trellisldp.org/ns/trellis#PreferAudit} named
 * graph.
 *
 * @author acoburn
 */
@ApplicationScoped
public class DefaultAuditService implements AuditService {

    @Override
    public List<Quad> creation(final Node subject, final Session session) {
        return auditData(subject, session, List.of(PROV.Activity, AS.Create));
    }

    @Override
    public List<Quad> deletion(final Node subject, final Session session) {
        return auditData(subject, session, List.of(PROV.Activity, AS.Delete));
    }

    @Override
    public List<Quad> update(final Node subject, final Session session) {
        return auditData(subject, session, List.of(PROV.Activity, AS.Update));
    }

    private List<Quad> auditData(final Node subject, final Session session, final List<Node> types) {
        final List<Quad> data = new ArrayList<>();
        final Node bnode = createBlankNode();
        data.add(Quad.create(PreferAudit, subject, PROV.wasGeneratedBy, bnode));
        types.forEach(t -> data.add(Quad.create(PreferAudit, bnode, type, t)));
        data.add(Quad.create(PreferAudit, bnode, PROV.wasAssociatedWith, session.getAgent()));
        data.add(Quad.create(PreferAudit, bnode, PROV.atTime,
                    createLiteralDT(session.getCreated().toString(), XSDDatatype.XSDdateTime)));
        session.getDelegatedBy().ifPresent(delegate ->
                data.add(Quad.create(PreferAudit, bnode, PROV.actedOnBehalfOf, delegate)));
        return data;
    }
}

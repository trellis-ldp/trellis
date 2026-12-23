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
package org.trellisldp.vocabulary;

import static org.apache.jena.graph.NodeFactory.createURI;

import org.apache.jena.graph.Node;

/**
 * RDF Terms from the W3C PROV Ontology.
 *
 * @see <a href="https://www.w3.org/TR/prov-o/">PROV Ontology</a>
 *
 * @author acoburn
 */
public final class PROV {

    /* Namespace */
    private static final String URI = "http://www.w3.org/ns/prov#";

    /* Classes */
    public static final Node Activity = createURI(getNamespace() + "Activity");
    public static final Node Agent = createURI(getNamespace() + "Agent");
    public static final Node Entity = createURI(getNamespace() + "Entity");

    /* Expanded Classes */
    public static final Node Bundle = createURI(getNamespace() + "Bundle");
    public static final Node Collection = createURI(getNamespace() + "Collection");
    public static final Node EmptyCollection = createURI(getNamespace() + "EmptyCollection");
    public static final Node Location = createURI(getNamespace() + "Location");
    public static final Node Organization = createURI(getNamespace() + "Organization");
    public static final Node Person = createURI(getNamespace() + "Person");
    public static final Node SoftwareAgent = createURI(getNamespace() + "SoftwareAgent");

    /* Qualified Classes */
    public static final Node ActivityInfluence = createURI(getNamespace() + "ActivityInfluence");
    public static final Node AgentInfluence = createURI(getNamespace() + "AgentInfluence");
    public static final Node Association = createURI(getNamespace() + "Association");
    public static final Node Attribution = createURI(getNamespace() + "Attribution");
    public static final Node Communication = createURI(getNamespace() + "Communication");
    public static final Node Delegation = createURI(getNamespace() + "Delegation");
    public static final Node Derivation = createURI(getNamespace() + "Derivation");
    public static final Node End = createURI(getNamespace() + "End");
    public static final Node EntityInfluence = createURI(getNamespace() + "EntityInfluence");
    public static final Node Generation = createURI(getNamespace() + "Generation");
    public static final Node Influence = createURI(getNamespace() + "Influence");
    public static final Node InstantaneousEvent = createURI(getNamespace() + "InstantaneousEvent");
    public static final Node Invalidation = createURI(getNamespace() + "Invalidation");
    public static final Node Plan = createURI(getNamespace() + "Plan");
    public static final Node PrimarySource = createURI(getNamespace() + "PrimarySource");
    public static final Node Quotation = createURI(getNamespace() + "Quotation");
    public static final Node Revision = createURI(getNamespace() + "Revision");
    public static final Node Start = createURI(getNamespace() + "Start");
    public static final Node Usage = createURI(getNamespace() + "Usage");

    /* Properties */
    public static final Node actedOnBehalfOf = createURI(getNamespace() + "actedOnBehalfOf");
    public static final Node endedAtTime = createURI(getNamespace() + "endedAtTime");
    public static final Node startedAtTime = createURI(getNamespace() + "startedAtTime");
    public static final Node used = createURI(getNamespace() + "used");
    public static final Node wasAssociatedWith = createURI(getNamespace() + "wasAssociatedWith");
    public static final Node wasAttributedTo = createURI(getNamespace() + "wasAttributedTo");
    public static final Node wasDerivedFrom = createURI(getNamespace() + "wasDerivedFrom");
    public static final Node wasGeneratedBy = createURI(getNamespace() + "wasGeneratedBy");
    public static final Node wasInformedBy = createURI(getNamespace() + "wasInformedBy");

    /* Expanded Properties */
    public static final Node alternateOf = createURI(getNamespace() + "alternateOf");
    public static final Node atLocation = createURI(getNamespace() + "atLocation");
    public static final Node generated = createURI(getNamespace() + "generated");
    public static final Node generatedAtTime = createURI(getNamespace() + "generatedAtTime");
    public static final Node hadMember = createURI(getNamespace() + "hadMember");
    public static final Node hadPrimarySource = createURI(getNamespace() + "hadPrimarySource");
    public static final Node influenced = createURI(getNamespace() + "influenced");
    public static final Node invalidated = createURI(getNamespace() + "invalidated");
    public static final Node invalidatedAtTime = createURI(getNamespace() + "invalidatedAtTime");
    public static final Node specializationOf = createURI(getNamespace() + "specializationOf");
    public static final Node value = createURI(getNamespace() + "value");
    public static final Node wasEndedBy = createURI(getNamespace() + "wasEndedBy");
    public static final Node wasInvalidatedBy = createURI(getNamespace() + "wasInvalidatedBy");
    public static final Node wasQuotedFrom = createURI(getNamespace() + "wasQuotedFrom");
    public static final Node wasRevisionOf = createURI(getNamespace() + "wasRevisionOf");
    public static final Node wasStartedBy = createURI(getNamespace() + "wasStartedBy");

    /* Qualified Properties */
    public static final Node activity = createURI(getNamespace() + "activity");
    public static final Node agent = createURI(getNamespace() + "agent");
    public static final Node atTime = createURI(getNamespace() + "atTime");
    public static final Node entity = createURI(getNamespace() + "entity");
    public static final Node hadActivity = createURI(getNamespace() + "hadActivity");
    public static final Node hadGeneration = createURI(getNamespace() + "hadGeneration");
    public static final Node hadPlan = createURI(getNamespace() + "hadPlan");
    public static final Node hadRole = createURI(getNamespace() + "hadRole");
    public static final Node hadUsage = createURI(getNamespace() + "hadUsage");
    public static final Node influencer = createURI(getNamespace() + "influencer");
    public static final Node qualifiedAssociation = createURI(getNamespace() + "qualifiedAssociation");
    public static final Node qualifiedAttribution = createURI(getNamespace() + "qualifiedAttribution");
    public static final Node qualifiedCommunication = createURI(getNamespace() + "qualifiedCommunication");
    public static final Node qualifiedDelegation = createURI(getNamespace() + "qualifiedDelegation");
    public static final Node qualifiedDerivation = createURI(getNamespace() + "qualifiedDerivation");
    public static final Node qualifiedEnd = createURI(getNamespace() + "qualifiedEnd");
    public static final Node qualifiedGeneration = createURI(getNamespace() + "qualifiedGeneration");
    public static final Node qualifiedInfluence = createURI(getNamespace() + "qualifiedInfluence");
    public static final Node qualifiedInvalidation = createURI(getNamespace() + "qualifiedInvalidation");
    public static final Node qualifiedPrimarySource = createURI(getNamespace() + "qualifiedPrimarySource");
    public static final Node qualifiedQuotation = createURI(getNamespace() + "qualifiedQuotation");
    public static final Node qualifiedRevision = createURI(getNamespace() + "qualifiedRevision");
    public static final Node qualifiedStart = createURI(getNamespace() + "qualifiedStart");
    public static final Node qualifiedUsage = createURI(getNamespace() + "qualifiedUsage");
    public static final Node wasInfluencedBy = createURI(getNamespace() + "wasInfluencedBy");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private PROV() {
        // prevent instantiation
    }
}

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
 * RDF Terms from the Dublin Core Vocabulary.
 *
 * @see <a href="http://dublincore.org/documents/dcmi-terms/">DCMI Metadata Terms</a>
 *
 * @author acoburn
 */
public final class DC {

    /* Namespace */
    private static final String URI = "http://purl.org/dc/terms/";

    /* Classes */
    public static final Node Agent = createURI(getNamespace() + "Agent");
    public static final Node AgentClass = createURI(getNamespace() + "AgentClass");
    public static final Node BibliographicResource = createURI(getNamespace() + "BibliographicResource");
    public static final Node FileFormat = createURI(getNamespace() + "FileFormat");
    public static final Node Frequency = createURI(getNamespace() + "Frequency");
    public static final Node Jurisdiction = createURI(getNamespace() + "Jurisdiction");
    public static final Node LicenseDocument = createURI(getNamespace() + "LicenseDocument");
    public static final Node LinguisticSystem = createURI(getNamespace() + "LinguisticSystem");
    public static final Node Location = createURI(getNamespace() + "Location");
    public static final Node LocationPeriodOrJurisdiction = createURI(getNamespace() + "LocationPeriodOrJurisdiction");
    public static final Node MediaType = createURI(getNamespace() + "MediaType");
    public static final Node MediaTypeOrExtent = createURI(getNamespace() + "MediaTypeOrExtent");
    public static final Node MethodOfAccrual = createURI(getNamespace() + "MethodOfAccrual");
    public static final Node MethodOfInstruction = createURI(getNamespace() + "MethodOfInstruction");
    public static final Node PeriodOfTime = createURI(getNamespace() + "PeriodOfTime");
    public static final Node PhysicalMedium = createURI(getNamespace() + "PhysicalMedium");
    public static final Node PhysicalResource = createURI(getNamespace() + "PhysicalResource");
    public static final Node Policy = createURI(getNamespace() + "Policy");
    public static final Node ProvenanceStatement = createURI(getNamespace() + "ProvenanceStatement");
    public static final Node RightsStatement = createURI(getNamespace() + "RightsStatement");
    public static final Node SizeOrDuration = createURI(getNamespace() + "SizeOrDuration");
    public static final Node Standard = createURI(getNamespace() + "Standard");

    /* Properties */
    public static final Node abstract_ = createURI(getNamespace() + "abstract");
    public static final Node accessRights = createURI(getNamespace() + "accessRights");
    public static final Node accrualMethod = createURI(getNamespace() + "accrualMethod");
    public static final Node accrualPeriodicity = createURI(getNamespace() + "accrualPeriodicity");
    public static final Node accrualPolicy = createURI(getNamespace() + "accrualPolicy");
    public static final Node alternative = createURI(getNamespace() + "alternative");
    public static final Node audience = createURI(getNamespace() + "audience");
    public static final Node available = createURI(getNamespace() + "available");
    public static final Node bibliographicCitation = createURI(getNamespace() + "bibliographicCitation");
    public static final Node conformsTo = createURI(getNamespace() + "conformsTo");
    public static final Node contributor = createURI(getNamespace() + "contributor");
    public static final Node coverage = createURI(getNamespace() + "coverage");
    public static final Node created = createURI(getNamespace() + "created");
    public static final Node creator = createURI(getNamespace() + "creator");
    public static final Node date = createURI(getNamespace() + "date");
    public static final Node dateAccepted = createURI(getNamespace() + "dateAccepted");
    public static final Node dateCopyrighted = createURI(getNamespace() + "dateCopyrighted");
    public static final Node dateSubmitted = createURI(getNamespace() + "dateSubmitted");
    public static final Node description = createURI(getNamespace() + "description");
    public static final Node educationLevel = createURI(getNamespace() + "educationLevel");
    public static final Node extent = createURI(getNamespace() + "extent");
    public static final Node format = createURI(getNamespace() + "format");
    public static final Node hasFormat = createURI(getNamespace() + "hasFormat");
    public static final Node hasPart = createURI(getNamespace() + "hasPart");
    public static final Node hasVersion = createURI(getNamespace() + "hasVersion");
    public static final Node identifier = createURI(getNamespace() + "identifier");
    public static final Node instructionalMethod = createURI(getNamespace() + "instructionalMethod");
    public static final Node isFormatOf = createURI(getNamespace() + "isFormatOf");
    public static final Node isPartOf = createURI(getNamespace() + "isPartOf");
    public static final Node isReferencedBy = createURI(getNamespace() + "isReferencedBy");
    public static final Node isReplacedBy = createURI(getNamespace() + "isReplacedBy");
    public static final Node isRequiredBy = createURI(getNamespace() + "isRequiredBy");
    public static final Node issued = createURI(getNamespace() + "issued");
    public static final Node isVersionOf = createURI(getNamespace() + "isVersionOf");
    public static final Node language = createURI(getNamespace() + "language");
    public static final Node license = createURI(getNamespace() + "license");
    public static final Node mediator = createURI(getNamespace() + "mediator");
    public static final Node medium = createURI(getNamespace() + "medium");
    public static final Node modified = createURI(getNamespace() + "modified");
    public static final Node provenance = createURI(getNamespace() + "provenance");
    public static final Node publisher = createURI(getNamespace() + "publisher");
    public static final Node references = createURI(getNamespace() + "references");
    public static final Node relation = createURI(getNamespace() + "relation");
    public static final Node replaces = createURI(getNamespace() + "replaces");
    public static final Node requires = createURI(getNamespace() + "requires");
    public static final Node rights = createURI(getNamespace() + "rights");
    public static final Node rightsHolder = createURI(getNamespace() + "rightsHolder");
    public static final Node source = createURI(getNamespace() + "source");
    public static final Node spatial = createURI(getNamespace() + "spatial");
    public static final Node subject = createURI(getNamespace() + "subject");
    public static final Node tableOfContents = createURI(getNamespace() + "tableOfContents");
    public static final Node temporal = createURI(getNamespace() + "temporal");
    public static final Node title = createURI(getNamespace() + "title");
    public static final Node type = createURI(getNamespace() + "type");
    public static final Node valid = createURI(getNamespace() + "valid");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private DC() {
        // prevent instantiation
    }
}


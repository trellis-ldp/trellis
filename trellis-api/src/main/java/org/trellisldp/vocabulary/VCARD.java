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
 * RDF Terms from the W3C vCARD Vocabulary.
 *
 * @see <a href="https://www.w3.org/TR/vcard-rdf">vCARD</a>
 *
 * @author acoburn
 */
public final class VCARD {

    /* Namespace */
    private static final String URI = "http://www.w3.org/2006/vcard/ns#";

    /* Classes */
    public static final Node Acquaintance = createURI(getNamespace() + "Acquaintance");
    public static final Node Address = createURI(getNamespace() + "Address");
    public static final Node Agent = createURI(getNamespace() + "Agent");
    public static final Node Cell = createURI(getNamespace() + "Cell");
    public static final Node Child = createURI(getNamespace() + "Child");
    public static final Node Colleague = createURI(getNamespace() + "Colleague");
    public static final Node Contact = createURI(getNamespace() + "Contact");
    public static final Node Coresident = createURI(getNamespace() + "Coresident");
    public static final Node Coworker = createURI(getNamespace() + "Coworker");
    public static final Node Crush = createURI(getNamespace() + "Crush");
    public static final Node Date = createURI(getNamespace() + "Date");
    public static final Node Emergency = createURI(getNamespace() + "Emergency");
    public static final Node Fax = createURI(getNamespace() + "Fax");
    public static final Node Female = createURI(getNamespace() + "Female");
    public static final Node Friend = createURI(getNamespace() + "Friend");
    public static final Node Gender = createURI(getNamespace() + "Gender");
    public static final Node Group = createURI(getNamespace() + "Group");
    public static final Node Home = createURI(getNamespace() + "Home");
    public static final Node Individual = createURI(getNamespace() + "Individual");
    public static final Node Kin = createURI(getNamespace() + "Kin");
    public static final Node Kind = createURI(getNamespace() + "Kind");
    public static final Node Location = createURI(getNamespace() + "Location");
    public static final Node Male = createURI(getNamespace() + "Male");
    public static final Node Me = createURI(getNamespace() + "Me");
    public static final Node Met = createURI(getNamespace() + "Met");
    public static final Node Muse = createURI(getNamespace() + "Muse");
    public static final Node Name = createURI(getNamespace() + "Name");
    public static final Node Neighbor = createURI(getNamespace() + "Neighbor");
    public static final Node None = createURI(getNamespace() + "None");
    public static final Node Organization = createURI(getNamespace() + "Organization");
    public static final Node Other = createURI(getNamespace() + "Other");
    public static final Node Pager = createURI(getNamespace() + "Pager");
    public static final Node Parent = createURI(getNamespace() + "Parent");
    public static final Node RelatedType = createURI(getNamespace() + "RelatedType");
    public static final Node Sibling = createURI(getNamespace() + "Sibling");
    public static final Node Spouse = createURI(getNamespace() + "Spouse");
    public static final Node Sweetheart = createURI(getNamespace() + "Sweetheart");
    public static final Node TelephoneType = createURI(getNamespace() + "TelephoneType");
    public static final Node Text = createURI(getNamespace() + "Text");
    public static final Node TextPhone = createURI(getNamespace() + "TextPhone");
    public static final Node Type = createURI(getNamespace() + "Type");
    public static final Node Unknown = createURI(getNamespace() + "Unknown");
    public static final Node VCard = createURI(getNamespace() + "VCard");
    public static final Node Video = createURI(getNamespace() + "Video");
    public static final Node Voice = createURI(getNamespace() + "Voice");
    public static final Node Work = createURI(getNamespace() + "Work");

    /* Object Properties */
    public static final Node hasAdditionalName = createURI(getNamespace() + "hasAdditionalName");
    public static final Node hasAddress = createURI(getNamespace() + "hasAddress");
    public static final Node hasCalendarBusy = createURI(getNamespace() + "hasCalendarBusy");
    public static final Node hasCalendarLink = createURI(getNamespace() + "hasCalendarLink");
    public static final Node hasCalendarRequest = createURI(getNamespace() + "hasCalendarRequest");
    public static final Node hasCategory = createURI(getNamespace() + "hasCategory");
    public static final Node hasCountryName = createURI(getNamespace() + "hasCountryName");
    public static final Node hasEmail = createURI(getNamespace() + "hasEmail");
    public static final Node hasFamilyName = createURI(getNamespace() + "hasFamilyName");
    public static final Node hasFN = createURI(getNamespace() + "hasFN");
    public static final Node hasGender = createURI(getNamespace() + "hasGender");
    public static final Node hasGeo = createURI(getNamespace() + "hasGeo");
    public static final Node hasGivenName = createURI(getNamespace() + "hasGivenName");
    public static final Node hasHonorificPrefix = createURI(getNamespace() + "hasHonorificPrefix");
    public static final Node hasHonorificSuffix = createURI(getNamespace() + "hasHonorificSuffix");
    public static final Node hasInstantMessage = createURI(getNamespace() + "hasInstantMessage");
    public static final Node hasKey = createURI(getNamespace() + "hasKey");
    public static final Node hasLanguage = createURI(getNamespace() + "hasLanguage");
    public static final Node hasLocality = createURI(getNamespace() + "hasLocality");
    public static final Node hasLogo = createURI(getNamespace() + "hasLogo");
    public static final Node hasMember = createURI(getNamespace() + "hasMember");
    public static final Node hasName = createURI(getNamespace() + "hasName");
    public static final Node hasNickname = createURI(getNamespace() + "hasNickname");
    public static final Node hasNote = createURI(getNamespace() + "hasNote");
    public static final Node hasOrganizationName = createURI(getNamespace() + "hasOrganizationName");
    public static final Node hasOrganizationUnit = createURI(getNamespace() + "hasOrganizationUnit");
    public static final Node hasPhoto = createURI(getNamespace() + "hasPhoto");
    public static final Node hasPostalCode = createURI(getNamespace() + "hasPostalCode");
    public static final Node hasRegion = createURI(getNamespace() + "hasRegion");
    public static final Node hasRelated = createURI(getNamespace() + "hasRelated");
    public static final Node hasRole = createURI(getNamespace() + "hasRole");
    public static final Node hasSound = createURI(getNamespace() + "hasSound");
    public static final Node hasSource = createURI(getNamespace() + "hasSource");
    public static final Node hasStreetAddress = createURI(getNamespace() + "hasStreetAddress");
    public static final Node hasTelephone = createURI(getNamespace() + "hasTelephone");
    public static final Node hasTitle = createURI(getNamespace() + "hasTitle");
    public static final Node hasUID = createURI(getNamespace() + "hasUID");
    public static final Node hasURL = createURI(getNamespace() + "hasURL");
    public static final Node hasValue = createURI(getNamespace() + "hasValue");

    /* Datatype Properties */
    public static final Node additional_name = createURI(getNamespace() + "additional-name");
    public static final Node anniversary = createURI(getNamespace() + "anniversary");
    public static final Node bday = createURI(getNamespace() + "bday");
    public static final Node category = createURI(getNamespace() + "category");
    public static final Node country_name = createURI(getNamespace() + "country-name");
    public static final Node family_name = createURI(getNamespace() + "family-name");
    public static final Node fn = createURI(getNamespace() + "fn");
    public static final Node given_name = createURI(getNamespace() + "given-name");
    public static final Node honorific_prefix = createURI(getNamespace() + "honorific-prefix");
    public static final Node honorific_suffix = createURI(getNamespace() + "honorific-suffix");
    public static final Node language = createURI(getNamespace() + "language");
    public static final Node locality = createURI(getNamespace() + "locality");
    public static final Node nickname = createURI(getNamespace() + "nickname");
    public static final Node note = createURI(getNamespace() + "note");
    public static final Node organization_name = createURI(getNamespace() + "organization-name");
    public static final Node organization_unit = createURI(getNamespace() + "organization-unit");
    public static final Node postal_code = createURI(getNamespace() + "postal-code");
    public static final Node prodid = createURI(getNamespace() + "prodid");
    public static final Node region = createURI(getNamespace() + "region");
    public static final Node rev = createURI(getNamespace() + "rev");
    public static final Node role = createURI(getNamespace() + "role");
    public static final Node sort_string = createURI(getNamespace() + "sort-string");
    public static final Node street_address = createURI(getNamespace() + "street-address");
    public static final Node title = createURI(getNamespace() + "title");
    public static final Node tz = createURI(getNamespace() + "tz");
    public static final Node value = createURI(getNamespace() + "value");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private VCARD() {
        // prevent instantiation
    }
}

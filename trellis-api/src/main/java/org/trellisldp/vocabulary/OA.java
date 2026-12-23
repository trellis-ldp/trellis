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
 * RDF Terms from the OA Vocabulary.
 *
 * @see <a href="https://www.w3.org/ns/oa">OA Vocabulary</a>
 *
 * @author acoburn
 */
public final class OA {

    /* Namespace */
    private static final String URI = "http://www.w3.org/ns/oa#";

    /* Classes */
    public static final Node Annotation = createURI(getNamespace() + "Annotation");
    public static final Node Choice = createURI(getNamespace() + "Choice");
    public static final Node CssSelector = createURI(getNamespace() + "CssSelector");
    public static final Node CssStyle = createURI(getNamespace() + "CssStyle");
    public static final Node DataPositionSelector = createURI(getNamespace() + "DataPositionSelector");
    public static final Node Direction = createURI(getNamespace() + "Direction");
    public static final Node FragmentSelector = createURI(getNamespace() + "FragmentSelector");
    public static final Node HttpRequestState = createURI(getNamespace() + "HttpRequestState");
    public static final Node Motivation = createURI(getNamespace() + "Motivation");
    public static final Node RangeSelector = createURI(getNamespace() + "RangeSelector");
    public static final Node ResourceSelection = createURI(getNamespace() + "ResourceSelection");
    public static final Node Selector = createURI(getNamespace() + "Selector");
    public static final Node SpecificResource = createURI(getNamespace() + "SpecificResource");
    public static final Node State = createURI(getNamespace() + "State");
    public static final Node Style = createURI(getNamespace() + "Style");
    public static final Node SvgSelector = createURI(getNamespace() + "SvgSelector");
    public static final Node TextPositionSelector = createURI(getNamespace() + "TextPositionSelector");
    public static final Node TextQuoteSelector = createURI(getNamespace() + "TextQuoteSelector");
    public static final Node TextualBody = createURI(getNamespace() + "TextualBody");
    public static final Node TimeState = createURI(getNamespace() + "TimeState");
    public static final Node XPathSelector = createURI(getNamespace() + "XPathSelector");

    /* Properties */
    public static final Node annotationService = createURI(getNamespace() + "annotationService");
    public static final Node bodyValue = createURI(getNamespace() + "bodyValue");
    public static final Node cachedSource = createURI(getNamespace() + "cachedSource");
    public static final Node canonical = createURI(getNamespace() + "canonical");
    public static final Node end = createURI(getNamespace() + "end");
    public static final Node exact = createURI(getNamespace() + "exact");
    public static final Node hasBody = createURI(getNamespace() + "hasBody");
    public static final Node hasEndSelector = createURI(getNamespace() + "hasEndSelector");
    public static final Node hasPurpose = createURI(getNamespace() + "hasPurpose");
    public static final Node hasScope = createURI(getNamespace() + "hasScope");
    public static final Node hasSelector = createURI(getNamespace() + "hasSelector");
    public static final Node hasSource = createURI(getNamespace() + "hasSource");
    public static final Node hasStartSelector = createURI(getNamespace() + "hasStartSelector");
    public static final Node hasState = createURI(getNamespace() + "hasState");
    public static final Node hasTarget = createURI(getNamespace() + "hasTarget");
    public static final Node motivatedBy = createURI(getNamespace() + "motivatedBy");
    public static final Node prefix = createURI(getNamespace() + "prefix");
    public static final Node processingLanguage = createURI(getNamespace() + "processingLanguage");
    public static final Node refinedBy = createURI(getNamespace() + "refinedBy");
    public static final Node renderedVia = createURI(getNamespace() + "renderedVia");
    public static final Node sourceDate = createURI(getNamespace() + "sourceDate");
    public static final Node sourceDateEnd = createURI(getNamespace() + "sourceDateEnd");
    public static final Node sourceDateStart = createURI(getNamespace() + "sourceDateStart");
    public static final Node start = createURI(getNamespace() + "start");
    public static final Node styleClass = createURI(getNamespace() + "styleClass");
    public static final Node styledBy = createURI(getNamespace() + "styledBy");
    public static final Node suffix = createURI(getNamespace() + "suffix");
    public static final Node textDirection = createURI(getNamespace() + "textDirection");
    public static final Node via = createURI(getNamespace() + "via");

    /* Named Individuals */
    public static final Node assessing = createURI(getNamespace() + "assessing");
    public static final Node bookmarking = createURI(getNamespace() + "bookmarking");
    public static final Node classifying = createURI(getNamespace() + "classifying");
    public static final Node commenting = createURI(getNamespace() + "commenting");
    public static final Node describing = createURI(getNamespace() + "describing");
    public static final Node editing = createURI(getNamespace() + "editing");
    public static final Node highlighting = createURI(getNamespace() + "highlighting");
    public static final Node identifying = createURI(getNamespace() + "identifying");
    public static final Node linking = createURI(getNamespace() + "linking");
    public static final Node ltrDirection = createURI(getNamespace() + "ltrDirection");
    public static final Node moderating = createURI(getNamespace() + "moderating");
    public static final Node questioning = createURI(getNamespace() + "questioning");
    public static final Node replying = createURI(getNamespace() + "replying");
    public static final Node rtlDirection = createURI(getNamespace() + "rtlDirection");
    public static final Node tagging = createURI(getNamespace() + "tagging");

    /* Prefer-related Classes */
    public static final Node PreferContainedDescriptions = createURI(getNamespace() + "PreferContainedDescriptions");
    public static final Node PreferContainedIRIs = createURI(getNamespace() + "PreferContainedIRIs");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private OA() {
        // prevent instantiation
    }
}

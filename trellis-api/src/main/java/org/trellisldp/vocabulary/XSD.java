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
 * RDF Terms from the XML Schema Datatype Vocabulary.
 *
 * @see <a href="https://www.w3.org/TR/xmlschema-2/">XML Schema Part 2</a>
 *
 * @author acoburn
 */
public final class XSD {

    /* Namespace */
    private static final String URI = "http://www.w3.org/2001/XMLSchema#";

    /* DataTypes */
    public static final Node anyURI = createURI(getNamespace() + "anyURI");
    public static final Node base64Binary = createURI(getNamespace() + "base64Binary");
    public static final Node boolean_ = createURI(getNamespace() + "boolean");
    public static final Node byte_ = createURI(getNamespace() + "byte");
    public static final Node date = createURI(getNamespace() + "date");
    public static final Node dateTime = createURI(getNamespace() + "dateTime");
    public static final Node dateTimeStamp = createURI(getNamespace() + "dateTimeStamp");
    public static final Node dayTimeDuration = createURI(getNamespace() + "dayTimeDuration");
    public static final Node decimal = createURI(getNamespace() + "decimal");
    public static final Node double_ = createURI(getNamespace() + "double");
    public static final Node duration = createURI(getNamespace() + "duration");
    public static final Node float_ = createURI(getNamespace() + "float");
    public static final Node gDay = createURI(getNamespace() + "gDay");
    public static final Node gMonth = createURI(getNamespace() + "gMonth");
    public static final Node gMonthDay = createURI(getNamespace() + "gMonthDay");
    public static final Node gYear = createURI(getNamespace() + "gYear");
    public static final Node gYearMonth = createURI(getNamespace() + "gYearMonth");
    public static final Node hexBinary = createURI(getNamespace() + "hexBinary");
    public static final Node integer = createURI(getNamespace() + "integer");
    public static final Node int_ = createURI(getNamespace() + "int");
    public static final Node language = createURI(getNamespace() + "language");
    public static final Node long_ = createURI(getNamespace() + "long");
    public static final Node negativeInteger = createURI(getNamespace() + "negativeInteger");
    public static final Node nonNegativeInteger = createURI(getNamespace() + "nonNegativeInteger");
    public static final Node nonPositiveInteger = createURI(getNamespace() + "nonPositiveInteger");
    public static final Node normalizedString = createURI(getNamespace() + "normalizedString");
    public static final Node positiveInteger = createURI(getNamespace() + "positiveInteger");
    public static final Node short_ = createURI(getNamespace() + "short");
    public static final Node string_ = createURI(getNamespace() + "string");
    public static final Node time = createURI(getNamespace() + "time");
    public static final Node token = createURI(getNamespace() + "token");
    public static final Node unsignedByte = createURI(getNamespace() + "unsignedByte");
    public static final Node unsignedInt = createURI(getNamespace() + "unsignedInt");
    public static final Node unsignedLong = createURI(getNamespace() + "unsignedLong");
    public static final Node unsignedShort = createURI(getNamespace() + "unsignedShort");
    public static final Node yearMonthDuration = createURI(getNamespace() + "yearMonthDuration");

    /**
     * get the namespace.
     *
     * @return namespace
     */
    public static String getNamespace() {
        return URI;
    }

    private XSD() {
        // prevent instantiation
    }
}

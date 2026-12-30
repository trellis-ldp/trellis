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
package org.trellisldp.jdbc;

import static org.apache.jena.graph.NodeFactory.createBlankNode;
import static org.apache.jena.graph.NodeFactory.createLiteralDT;
import static org.apache.jena.graph.NodeFactory.createLiteralLang;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.langString;
import static org.junit.jupiter.api.Assertions.*;

import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.graph.Node;
import org.apache.jena.vocabulary.XSD;
import org.junit.jupiter.api.Test;
import org.trellisldp.vocabulary.LDP;

/**
 * DB Utility tests.
 */
class DBUtilsTest {

    @Test
    void testGetObjectValue() {
        final String url = "http://example.com/resource";
        final Node iri = createURI(url);
        assertEquals(url, DBUtils.getObjectValue(iri));

        final String lexicalForm = "A literal value";
        final Node literal = createLiteralLang(lexicalForm, "en");
        assertEquals(lexicalForm, DBUtils.getObjectValue(literal));

        assertNull(DBUtils.getObjectValue(createBlankNode()));
    }

    @Test
    void testGetObjectLang() {
        final String lexicalForm = "A literal value";
        final String lang = "en";
        final Node literal = createLiteralLang(lexicalForm, lang);
        assertEquals(lang, DBUtils.getObjectLang(literal));

        assertNull(DBUtils.getObjectLang(createLiteralString(lexicalForm)));
        assertNull(DBUtils.getObjectLang(createURI("http://example.com/")));
    }

    @Test
    void testGetObjectDatatype() {
        final String lexicalForm = "5";
        final Node literal = createLiteralDT(lexicalForm, XSDDatatype.XSDpositiveInteger);
        assertEquals(XSD.positiveInteger.getURI(), DBUtils.getObjectDatatype(literal));

        assertEquals(langString.getURI(), DBUtils.getObjectDatatype(createLiteralLang(lexicalForm, "en")));
        assertEquals(XSD.xstring.getURI(), DBUtils.getObjectDatatype(createLiteralString(lexicalForm)));
        assertNull(DBUtils.getObjectDatatype(createURI("http://example.com/")));
    }

    @Test
    void testGetBinary() {
        assertNotNull(DBUtils.getBinaryMetadata(LDP.NonRDFSource, "file:///path/to/resource", "text/plain", null));
        assertNull(DBUtils.getBinaryMetadata(LDP.RDFSource, "file:///path/to/resource", "text/plain", 5L));
        assertNull(DBUtils.getBinaryMetadata(LDP.NonRDFSource, null, "text/plain", 5L));
    }
}

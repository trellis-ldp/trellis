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

import static org.trellisldp.api.TrellisUtils.createIRI;

import org.apache.jena.graph.Node;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.vocabulary.LDP;

/**
 * Utilities for the DB resource service.
 */
final class DBUtils {

    static String getObjectValue(final Node term) {
        if (term.isURI()) {
            return term.getURI();
        } else if (term.isLiteral()) {
            return term.getLiteralLexicalForm();
        }
        return null;
    }

    static String getObjectLang(final Node term) {
        if (term.isLiteral()) {
            // Jena uses an empty string for literals without a language tag
            final String lang = term.getLiteralLanguage();
            return lang.isEmpty() ? null : lang;
        }
        return null;
    }

    static String getObjectDatatype(final Node term) {
        if (term.isLiteral()) {
            return term.getLiteralDatatypeURI();
        }
        return null;
    }

    static BinaryMetadata getBinaryMetadata(final Node ixnModel, final String location, final String format,
            final Long size) {
        if (LDP.NonRDFSource.equals(ixnModel) && location != null) {
            return BinaryMetadata.builder(createIRI(location)).mimeType(format).size(size).build();
        }
        return null;
    }

    private DBUtils() {
        // prevent instantiation
    }
}

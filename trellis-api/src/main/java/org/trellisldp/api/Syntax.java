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
package org.trellisldp.api;

import org.apache.jena.riot.Lang;
import org.apache.jena.riot.LangBuilder;

/**
 * Additional RDF Syntax definitions.
 */
public final class Syntax {

    /**
     * SPARQL-Update syntax.
     */
    public static final Lang SPARQL_UPDATE = LangBuilder.create("SPARQL-Update", "application/sparql-update")
        .addFileExtensions("ru").build();

    /**
     * LD-Patch syntax.
     */
    public static final Lang LD_PATCH = LangBuilder.create("LD-Patch", "text/ldpatch")
        .addFileExtensions("ldp").build();

    private Syntax() {
        // prevent instantiation
    }
}

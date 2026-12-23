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

import static org.junit.jupiter.api.Assertions.*;
import static org.trellisldp.api.Syntax.LD_PATCH;
import static org.trellisldp.api.Syntax.SPARQL_UPDATE;

import java.util.List;

import org.junit.jupiter.api.Test;

class SyntaxTest {

    @Test
    void testSparqlUpdate() {
        assertEquals("SPARQL-Update", SPARQL_UPDATE.getName(), "Incorrect name for SPARQL-Update!");
        assertEquals("application/sparql-update", SPARQL_UPDATE.getHeaderString(),
                "Incorrect media type for SPARQL-Update!");
        assertEquals(List.of("ru"), SPARQL_UPDATE.getFileExtensions(), "Incorrect extension for SPARQL-Update!");
        assertNotEquals(SPARQL_UPDATE, LD_PATCH, "SPARQL-Update equals LD-PATCH???");
    }

    @Test
    void testLDPatch() {
        assertEquals("LD-Patch", LD_PATCH.getName(), "Incorrect name for LD-Patch");
        assertEquals("text/ldpatch", LD_PATCH.getHeaderString(), "Incorrect media type for LD-Patch!");
        assertEquals(List.of("ldp"), LD_PATCH.getFileExtensions(), "Incorrect extension for LD-Patch!");
    }
}

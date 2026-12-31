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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;

import org.apache.jena.atlas.json.JSON;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.trellisldp.api.Linkset.LinkContext;
import org.trellisldp.api.Linkset.LocalizedText;
import org.trellisldp.api.Linkset.Target;
import org.trellisldp.api.Linkset.Text;

class LinksetTest {

    private static final String HREF = "https://example.com/foo";
    private static final String ANCHOR = "https://example.net/bar";

    @Test
    void testAllAttributes() {
        final String json = """
            {"linkset": [
              {"anchor": "https://example.net/bar",
               "next": [
                 {"href": "https://example.com/foo", "type": "text/html", "title": "Next chapter",
                  "title*": [{"value": "nächstes Kapitel", "language": "de"}], "hreflang": ["en", "de"],
                  "media": "print", "foo": ["foovalue"], "bar": ["barone", "bartwo"],
                  "baz*": [{"value": "bazvalue", "language": "en"}, {"value": "no language"}]}],
               "https://example.com/rel": [{"href": ""}]},
              {"next": []}]}
            """;
        final Linkset expected = new Linkset(List.of(
                    new LinkContext(ANCHOR, Map.of(
                            "next", List.of(new Target(HREF, "text/html", "Next chapter",
                                    List.of(new LocalizedText("nächstes Kapitel", "de")), List.of("en", "de"), "print",
                                    Map.of("foo", List.of(new Text("foovalue")),
                                        "bar", List.of(new Text("barone"), new Text("bartwo")),
                                        "baz*", List.of(new LocalizedText("bazvalue", "en"),
                                            new LocalizedText("no language", null))))),
                            "https://example.com/rel", List.of(Target.of("")))),
                    new LinkContext(null, Map.of("next", List.of()))));

        assertEquals(expected, Linkset.fromJson(json));
        assertEquals(JSON.parse(json), JSON.parse(expected.toJson()));
        assertEquals(JSON.parse(json), JSON.parse(Linkset.fromJson(json).toJson()));
    }

    @Test
    void testMinimal() {
        final Linkset linkset = new Linkset(List.of(new LinkContext(ANCHOR, Map.of("up", List.of(Target.of(HREF))))));
        assertEquals("""
            {"linkset":[{"anchor":"https://example.net/bar","up":[{"href":"https://example.com/foo"}]}]}\
            """, linkset.toJson());
        assertEquals(linkset, Linkset.fromJson(linkset.toJson()));
        assertEquals("{\"linkset\":[]}", new Linkset(List.of()).toJson());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "null", "[]", "{}", "{\"linkset\": null}", "{\"linkset\": {}}", "{\"linkset\": [null]}",
        "{\"linkset\": []} {}",
        "{\"linkset\": [], \"other\": []}",
        "{\"linkset\": [{\"anchor\": 1}]}",
        "{\"linkset\": [{\"next\": {\"href\": \"\"}}]}",
        "{\"linkset\": [{\"next\": null}]}",
        "{\"linkset\": [{\"next\": [\"https://example.com/\"]}]}",
        "{\"linkset\": [{\"next\": [{\"title\": \"No href\"}]}]}",
        "{\"linkset\": [{\"next\": [], \"next\": []}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"title\": true}]}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"title\": 1.5}]}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"hreflang\": \"en\"}]}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"title*\": [\"text\"]}]}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"foo\": \"text\"}]}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"foo\": [1]}]}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"foo*\": [{\"language\": \"en\"}]}]}]}",
        "{\"linkset\": [{\"next\": [{\"href\": \"\", \"foo*\": [{\"value\": \"a\", \"other\": \"b\"}]}]}]}"
    })
    void testInvalid(final String json) {
        assertThrows(IllegalArgumentException.class, () -> Linkset.fromJson(json));
    }
}

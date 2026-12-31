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
package org.trellisldp.quarkus.lws.triplestore;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;

import jakarta.ws.rs.core.MediaType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(PagingTest.SmallPages.class)
class PagingTest {

    private static final Pattern MEMBER = Pattern.compile("/storage/[0-9a-f-]{36}");
    private static final Pattern NEXT = Pattern.compile("<([^>]*)>;\\s*rel=\"next\"");

    @Test
    void readPages() {
        final String container = create("/storage/", "<https://www.w3.org/ns/lws#Container>; rel=\"type\"");
        final List<String> members = new ArrayList<>();
        // The member that a cursor refers to can be a container
        for (int i = 0; i < 5; i++) {
            final String type = i % 2 == 0 ? "Container" : "DataResource";
            members.add(create(container, "<https://www.w3.org/ns/lws#" + type + ">; rel=\"type\""));
        }

        final List<String> found = new ArrayList<>();
        final List<Integer> sizes = new ArrayList<>();
        String url = container;
        while (url != null) {
            assertTrue(sizes.size() < 3, "Check that the pages end");
            final Response res = given().accept("application/n-triples").when().get(url);
            assertEquals(200, res.statusCode());
            final List<String> page = res.asString().lines().filter(l -> l.contains("ldp#contains"))
                .map(line -> getMember(line, container)).toList();
            found.addAll(page);
            sizes.add(page.size());
            url = getNext(res);
        }
        assertEquals(List.of(2, 2, 1), sizes);
        assertEquals(new HashSet<>(members), new HashSet<>(found));

        // The LWS form has the same pages
        final Response listing = given().accept("application/ld+json").when().get(container);
        assertEquals(200, listing.statusCode());
        assertEquals(MediaType.valueOf("application/ld+json; profile=\"https://www.w3.org/ns/lws/v1\""),
                MediaType.valueOf(listing.contentType()));
        assertEquals(5, listing.jsonPath().getInt("totalItems"));
        assertEquals(found.subList(0, 2), listing.jsonPath().getList("items.id"));
        assertNotNull(getNext(listing));
        final Response json = given().accept("application/json").when().get(container);
        assertEquals("application/json", json.contentType());
        assertEquals(listing.asString(), json.asString());

        // The scan continues after a member that no longer exists
        final String next = getNext(given().when().get(container));
        given().when().delete(found.get(1)).then().assertThat().statusCode(204);
        final Response res = given().accept("application/n-triples").when().get(next);
        assertEquals(200, res.statusCode());
        assertTrue(res.asString().contains(found.get(2)));
        assertTrue(res.asString().contains(found.get(3)));
        given().when().delete(next).then().assertThat().statusCode(405);
    }

    @Test
    void readTitles() {
        final String container = create("/storage/", "<https://www.w3.org/ns/lws#Container>; rel=\"type\"");
        // The title is in the description. The server does not read the content.
        final String member = given().contentType("text/turtle")
            .body("<> <http://purl.org/dc/terms/title> \"Content\" .")
            .when().post(container).then().assertThat().statusCode(201).extract().header("Location");
        given().contentType("text/turtle")
            .body("<> <http://purl.org/dc/terms/title> \"A title\"@en ; <http://purl.org/dc/terms/subject> \"Other\" .")
            .when().put(member + "/description").then().assertThat().statusCode(204);

        final Response json = given().accept("application/json").when().get(container);
        assertEquals(200, json.statusCode());
        assertEquals(List.of(Map.of("@value", "A title", "@language", "en")),
                json.jsonPath().getList("items.'http://purl.org/dc/terms/title'"));
        final Response rdf = given().accept("application/n-triples").when().get(container);
        assertTrue(rdf.asString().contains("<" + member + "> <http://purl.org/dc/terms/title> \"A title\"@en ."));
        assertFalse(rdf.asString().contains("Other"));

        final Response storage = given().when().get("/");
        assertEquals(List.of(List.of("http://purl.org/dc/terms/title")),
                storage.jsonPath().getList("capability.properties"));
    }

    private static String create(final String container, final String type) {
        return given().header("Link", type).contentType("text/turtle").body("").when().post(container).then()
            .assertThat().statusCode(201).extract().header("Location");
    }

    private static String getMember(final String triple, final String container) {
        assertTrue(triple.startsWith("<" + container + "> "));
        final String object = triple.substring(triple.lastIndexOf('<') + 1, triple.lastIndexOf('>'));
        assertTrue(MEMBER.matcher(object).find());
        return object;
    }

    private static String getNext(final Response res) {
        return res.headers().getValues("Link").stream().map(NEXT::matcher).filter(Matcher::find)
            .map(matcher -> matcher.group(1)).findFirst().orElse(null);
    }

    public static class SmallPages implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // The application that ran before this one still holds the lock on the default location
            return Map.of(
                    "trellis.lws.page-size", "2",
                    "trellis.triplestore.rdf-location", "target/data/paging-rdf");
        }
    }
}

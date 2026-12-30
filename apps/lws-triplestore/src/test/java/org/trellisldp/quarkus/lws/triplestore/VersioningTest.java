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
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.hamcrest.Matchers.*;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

import java.util.Map;

import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(VersioningTest.VersioningEnabled.class)
class VersioningTest {

    private static final String TURTLE = "text/turtle";
    private static final String TITLE = "<> <http://purl.org/dc/terms/title> ";

    @Test
    void rdfVersions() throws Exception {
        final String url = given().contentType(TURTLE).body(TITLE + "\"Title 1\" .").when().post("/storage/").then()
            .assertThat().statusCode(201).extract().header("Location");
        final String first = getCurrentVersion(url);
        // Versions have a resolution of one second
        SECONDS.sleep(1);
        given().contentType(TURTLE).body(TITLE + "\"Title 2\" .").when().put(url).then().assertThat().statusCode(204);
        final String second = getCurrentVersion(url);

        given().when().get(first).then().assertThat()
            .statusCode(200)
            .header("Memento-Datetime", notNullValue())
            .body(containsString("Title 1"), not(containsString("Title 2")));
        given().when().get(second).then().assertThat()
            .statusCode(200)
            .body(containsString("Title 2"), not(containsString("Title 1")));
        given().when().get(url + "/timemap").then().assertThat()
            .statusCode(200)
            .contentType("application/link-format")
            .body(containsString("<" + first + ">"), containsString("<" + second + ">"));
        given().when().put(first).then().assertThat().statusCode(405);

        given().when().delete(url).then().assertThat().statusCode(204);
        given().when().get(first).then().assertThat().statusCode(410);
    }

    @Test
    void binaryVersions() throws Exception {
        final String url = given().contentType("text/plain").body("Text 1").when().post("/storage/").then()
            .assertThat().statusCode(201).extract().header("Location");
        final String first = getCurrentVersion(url);
        SECONDS.sleep(1);
        given().contentType("text/plain").body("Text 2").when().put(url).then().assertThat().statusCode(204);

        given().when().get(first).then().assertThat().statusCode(200).body(equalTo("Text 1"));
        given().when().get(url).then().assertThat().statusCode(200).body(equalTo("Text 2"));
        given().when().delete(url).then().assertThat().statusCode(204);
    }

    private static String getCurrentVersion(final String url) {
        return given().redirects().follow(false).header("Accept-Datetime", "Fri, 01 Jan 2100 00:00:00 GMT").when()
            .get(url).then().assertThat()
            .statusCode(302)
            .header("Location", startsWith(url + "/versions/"))
            .extract().header("Location");
    }

    public static class VersioningEnabled implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // The application that ran before this one still holds the lock on the default location
            return Map.of(
                    "trellis.http.versioning", "true",
                    "trellis.triplestore.rdf-location", "target/data/versioning-rdf");
        }
    }
}

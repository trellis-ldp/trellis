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
package org.trellisldp.quarkus.lws.database;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import jakarta.inject.Inject;

import java.net.URL;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.trellisldp.http.ResourceAddressing;

@DisabledOnOs(value = WINDOWS, disabledReason = "Dev Services needs Linux containers")
@QuarkusTest
class ApplicationTest {

    private static final String ROOT = "https://example.com/storage/";

    @TestHTTPResource(value = "/health/ready", management = true)
    URL readyUrl;

    @Inject
    ResourceAddressing addressing;

    @Test
    void readinessCheckTest() {
        given().when().get(readyUrl).then().assertThat()
            .contentType(ContentType.JSON)
            .statusCode(200);
    }

    @Test
    void lwsAddressing() {
        assertEquals(ROOT + "timemap", addressing.getTimemapUrl(ROOT));
    }

    @Test
    void rootContainer() {
        given().when().get("/storage/").then().assertThat()
            .statusCode(200)
            .contentType("text/turtle")
            .header("Link", notNullValue())
            .body(containsString("BasicContainer"));
        final List<String> links = given().when().head("/storage/").then().assertThat()
            .statusCode(200)
            .extract().headers().getValues("Link");
        assertTrue(links.stream().anyMatch(l -> l.contains("/storage/description>") && l.contains("describedby")));
        assertTrue(links.stream().noneMatch(l -> l.contains("acl")));
    }

    @Test
    void rootDescription() {
        given().when().get("/storage/description").then().assertThat().statusCode(200);
    }

    @Test
    void writeResources() {
        final String type = "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\"";
        final String container = given().header("Link", type).contentType("text/turtle")
            .body("<> <http://purl.org/dc/terms/title> \"A container\" .").when().post("/storage/").then().assertThat()
            .statusCode(201)
            .header("Location", matchesPattern(".*/storage/[0-9a-f-]{36}"))
            .extract().header("Location");
        final String binary = given().contentType("text/plain").body("Some text").when().post(container).then()
            .assertThat()
            .statusCode(201)
            .header("Location", matchesPattern(".*/storage/[0-9a-f-]{36}"))
            .extract().header("Location");

        given().when().get("/storage/").then().assertThat().statusCode(200).body(containsString(container));
        given().when().get(container).then().assertThat()
            .statusCode(200)
            .body(containsString("A container"), containsString(binary));
        given().when().get(binary).then().assertThat()
            .statusCode(200)
            .contentType("text/plain")
            .body(equalTo("Some text"));

        given().when().delete(container).then().assertThat().statusCode(409);
        given().when().delete(binary).then().assertThat().statusCode(204);
        given().when().get(binary).then().assertThat().statusCode(410);
        given().when().get(container).then().assertThat().statusCode(200).body(not(containsString(binary)));
        given().when().delete(container).then().assertThat().statusCode(204);
        given().when().post(container).then().assertThat().statusCode(410);
        given().when().delete("/storage/").then().assertThat().statusCode(405).header("Allow", containsString("POST"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/storage/acl", "/?ext=acl", "/storage/linkset", "/%73torage/"})
    void noLdpResources(final String path) {
        given().urlEncodingEnabled(false).when().get(path).then().assertThat()
            .statusCode(404)
            .contentType("application/problem+json");
    }
}

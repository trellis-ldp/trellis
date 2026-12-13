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
package org.trellisldp.quarkus.database;

import static io.restassured.RestAssured.get;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;

@DisabledOnOs(value = WINDOWS, disabledReason = "Dev Services needs Linux containers")
@QuarkusTest
class ApplicationTest {

    @Test
    void healthCheckTest() {
        given().when().get("/q/health").then().assertThat()
            .contentType(ContentType.JSON)
            .statusCode(200);
    }

    @Test
    void readinessCheckTest() {
        given().when().get("/q/health/ready").then().assertThat()
            .contentType(ContentType.JSON)
            .statusCode(200);
    }

    @Test
    void livenessCheckTest() {
        given().when().get("/q/health/live").then().assertThat()
            .contentType(ContentType.JSON)
            .statusCode(200);
    }

    @Test
    void rootResourceContentType() {
        given().when().get("/").then().assertThat()
            .contentType("text/turtle")
            .statusCode(200);
    }

    @Test
    void rootResourceLinkHeaders() {
        final List<String> links = get("/").getHeaders().getValues("Link");
        assertTrue(links.contains("<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\""));
        assertTrue(links.contains("<http://www.w3.org/ns/ldp#Resource>; rel=\"type\""));
    }

    @Test
    void corsPreflight() {
        given().header("Origin", "https://app.example.com")
            .header("Access-Control-Request-Method", "PUT")
            .header("Access-Control-Request-Headers", "Content-Type,Link")
            .when().options("/").then().assertThat()
            .statusCode(200)
            .header("Access-Control-Allow-Origin", "https://app.example.com");
    }

    @Test
    void corsExposedHeaders() {
        final String exposed = given().header("Origin", "https://app.example.com").when().get("/")
            .getHeader("Access-Control-Expose-Headers");
        assertNotNull(exposed, "Missing Access-Control-Expose-Headers!");
        assertTrue(exposed.contains("Link"), "Link header is not exposed!");
    }

    @Test
    void timedMetrics() {
        get("/").then().statusCode(200);
        final String metrics = get("/q/metrics").then().statusCode(200).extract().asString();
        assertTrue(metrics.lines().anyMatch(line -> line.startsWith("method_timed_seconds_count")
                    && line.contains("class=\"org.trellisldp.http.TrellisHttpResource\"")
                    && line.contains("method=\"getResource\"")),
                "Missing timer for the HTTP resource!");
        assertTrue(metrics.lines().anyMatch(line -> line.startsWith("method_timed_seconds_count")
                    && line.contains("class=\"org.trellisldp.webac.WebAcFilter\"")),
                "Missing timer for the WebAC filter!");
    }

    @Test
    void rootResourceBody() {
        final String body = get("/").getBody().asString();
        assertTrue(body.contains("ldp:BasicContainer"));
    }
}

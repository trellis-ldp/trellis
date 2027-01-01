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
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

import java.net.URL;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;

@DisabledOnOs(value = WINDOWS, disabledReason = "Dev Services needs Linux containers")
@QuarkusTest
class ApplicationTest {

    private static final String PROBLEM_JSON = "application/problem+json";

    @TestHTTPResource(value = "/health", management = true)
    URL healthUrl;

    @TestHTTPResource(value = "/health/ready", management = true)
    URL readyUrl;

    @TestHTTPResource(value = "/health/live", management = true)
    URL liveUrl;

    @TestHTTPResource(value = "/metrics", management = true)
    URL metricsUrl;

    @TestHTTPResource(value = "/openapi", management = true)
    URL openapiUrl;

    @TestHTTPResource("/")
    URL rootUrl;

    @Test
    void healthCheckTest() {
        given().when().get(healthUrl).then().assertThat()
            .contentType(ContentType.JSON)
            .statusCode(200);
    }

    @Test
    void readinessCheckTest() {
        given().when().get(readyUrl).then().assertThat()
            .contentType(ContentType.JSON)
            .statusCode(200);
    }

    @Test
    void livenessCheckTest() {
        given().when().get(liveUrl).then().assertThat()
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
    void createInDeletedContainer() {
        final String container = "/deleted-container/";
        given().header("Link", "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\"").contentType("text/turtle")
            .when().put(container).then().assertThat().statusCode(201);
        given().when().delete(container).then().assertThat().statusCode(204);
        given().contentType("text/plain").body("Some text").when().put(container + "child").then().assertThat()
            .statusCode(409);
        given().when().get(container + "child").then().assertThat().statusCode(404);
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
    void corsConditionalHeaders() {
        final String headers = "If-Match,If-None-Match,If-Modified-Since,If-Unmodified-Since";
        final String allowed = given().header("Origin", "https://app.example.com")
            .header("Access-Control-Request-Method", "PUT")
            .header("Access-Control-Request-Headers", headers)
            .when().options("/").then().assertThat()
            .statusCode(200)
            .extract().header("Access-Control-Allow-Headers");
        assertNotNull(allowed);
        for (final String header : headers.split(",")) {
            assertTrue(allowed.contains(header), header);
        }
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
        final String metrics = get(metricsUrl).then().statusCode(200).extract().asString();
        assertTrue(metrics.lines().anyMatch(line -> line.startsWith("method_timed_seconds_count")
                    && line.contains("class=\"org.trellisldp.ldp.TrellisHttpResource\"")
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

    @Test
    void openApiOnManagementInterface() {
        given().when().get(openapiUrl).then().assertThat().statusCode(200);
    }

    @Test
    void managementEndpointsNotOnMainPort() {
        given().when().get("/q/health").then().assertThat().statusCode(404).contentType(PROBLEM_JSON);
    }

    @Test
    void missingResourceProblem() {
        final JsonPath problem = given().when().get("/no-such-resource").then().assertThat()
            .statusCode(404).contentType(PROBLEM_JSON).extract().jsonPath();
        assertEquals(404, problem.getInt("status"));
        assertEquals("Not Found", problem.getString("title"));
        assertEquals("/no-such-resource", problem.getString("instance"));
    }

    @Test
    void invalidHeaderProblem() {
        final JsonPath problem = given().header("Accept-Datetime", "not a date").when().get("/").then().assertThat()
            .statusCode(400).contentType(PROBLEM_JSON).extract().jsonPath();
        assertEquals("Invalid Accept-Datetime header", problem.getString("detail"));
    }

    @Test
    void constraintViolationProblem() {
        final Response res = given().contentType("text/turtle")
            .body("<> <http://www.w3.org/ns/ldp#membershipResource> \"not an IRI\" .")
            .when().put("/constraint-violation");
        res.then().assertThat().statusCode(409).contentType(PROBLEM_JSON);
        final List<String> links = res.getHeaders().getValues("Link");
        assertTrue(links.contains("<http://www.trellisldp.org/ns/trellis#InvalidRange>; "
                    + "rel=\"http://www.w3.org/ns/ldp#constrainedBy\""), "Missing InvalidRange constraint!");
        assertTrue(links.contains("<http://www.trellisldp.org/ns/trellis#InvalidProperty>; "
                    + "rel=\"http://www.w3.org/ns/ldp#constrainedBy\""), "Missing InvalidProperty constraint!");
        assertTrue(res.jsonPath().getString("detail").contains("http://www.trellisldp.org/ns/trellis#InvalidRange"));
    }

    @Test
    void aclChangeTakesEffectImmediately() {
        // Storage may outlive a test run, so each run uses a new resource
        final String path = "acl-change-" + UUID.randomUUID();
        given().contentType("text/turtle").body("<> <http://purl.org/dc/terms/title> \"Title\" .")
            .when().put("/" + path).then().assertThat().statusCode(201);
        get("/" + path).then().assertThat().statusCode(200);

        // The replacement ACL no longer grants read access
        given().contentType("text/turtle")
            .body("""
                PREFIX acl: <http://www.w3.org/ns/auth/acl#>
                PREFIX foaf: <http://xmlns.com/foaf/0.1/>
                <#auth> a acl:Authorization ;
                    acl:mode acl:Control ;
                    acl:agentClass foaf:Agent ;
                    acl:accessTo <%s%s> .
                """.formatted(rootUrl, path))
            .when().put("/" + path + "?ext=acl").then().assertThat().statusCode(204);
        get("/" + path).then().assertThat().statusCode(401);
    }

    @Test
    void createWithoutContainer() {
        final String document = "/parent-document-" + UUID.randomUUID();
        final String missing = "/parent-missing-" + UUID.randomUUID();
        given().contentType("text/plain").body("Some text").when().put(document).then().assertThat()
            .statusCode(201);
        for (final String parent : List.of(document, missing)) {
            final String child = parent + "/child";
            given().contentType("text/plain").body("Some text").when().put(child).then().assertThat()
                .statusCode(409);
            given().contentType("application/sparql-update")
                .body("INSERT DATA { <> a <urn:example:Type> }".getBytes(UTF_8))
                .when().patch(child).then().assertThat().statusCode(409);
            given().when().get(child).then().assertThat().statusCode(404);
        }
    }

    @Test
    void methodNotAllowedProblem() {
        final Response res = given().when().post("/?ext=timemap");
        res.then().assertThat().statusCode(405).contentType(PROBLEM_JSON);
        assertTrue(res.getHeader("Allow").contains("GET"), "Missing Allow header!");
    }

    @Test
    void requestBodyTooLargeProblem() {
        final JsonPath problem = given().contentType("text/plain").body(new byte[10 * 1024 * 1024 + 1])
            .when().post("/").then().assertThat().statusCode(413).contentType(PROBLEM_JSON).extract().jsonPath();
        assertEquals(413, problem.getInt("status"));
    }

    @Test
    void notModifiedHasNoBody() {
        final String etag = get("/").getHeader("ETag");
        final Response res = given().header("If-None-Match", etag).when().get("/");
        res.then().assertThat().statusCode(304);
        assertTrue(res.getBody().asString().isEmpty(), "Unexpected body for a 304 response!");
    }

    @Test
    void invalidRdfProblemHidesParserDetails() {
        final JsonPath problem = given().contentType("text/turtle").body("<> <http://example.com/p").when()
            .post("/").then().assertThat().statusCode(400).contentType(PROBLEM_JSON).extract().jsonPath();
        assertEquals("The request body is not valid Turtle", problem.getString("detail"));
    }

    @Test
    void invalidUpdateProblemHidesParserDetails() {
        final JsonPath problem = given().contentType("application/sparql-update")
            .body("NOT AN UPDATE".getBytes(UTF_8)).when().patch("/").then().assertThat()
            .statusCode(400).contentType(PROBLEM_JSON).extract().jsonPath();
        assertEquals("The request body is not a valid SPARQL-Update", problem.getString("detail"));
    }
}

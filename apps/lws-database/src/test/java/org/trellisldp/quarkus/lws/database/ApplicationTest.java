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
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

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
    private static final String SPARQL_UPDATE = "application/sparql-update";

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
    void storageDescription() {
        final String root = given().accept("application/cid").when().get("/").then().assertThat()
            .statusCode(200)
            .contentType(equalTo("application/cid"))
            .extract().jsonPath().getString("service.find { it.type == 'StorageRoot' }.serviceEndpoint");
        assertTrue(root.endsWith("/storage/"));
        given().when().get(root).then().assertThat().statusCode(200);
        given().when().head("/").then().assertThat().statusCode(200).contentType(equalTo("application/cid"));
        // There is no ext parameter in LWS
        given().when().get("/?ext=acl").then().assertThat().statusCode(200).contentType(equalTo("application/cid"));
        given().when().delete("/").then().assertThat().statusCode(405);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/storage/", "/storage/a%2Fb%20c?q=%C3%A9"})
    void resourceMetadata(final String path) {
        given().urlEncodingEnabled(false).when().get("/.well-known/oauth-protected-resource" + path).then().assertThat()
            .statusCode(200)
            .contentType(equalTo("application/json"))
            .body("resource", allOf(startsWith("http"), endsWith(path)))
            .body("authorization_servers", contains("https://as.example.com"));
    }

    @Test
    void resourceMetadataWithoutPath() {
        given().when().get("/.well-known/oauth-protected-resource").then().assertThat()
            .statusCode(200)
            .body("resource", endsWith("/"));
        given().when().post("/.well-known/oauth-protected-resource").then().assertThat().statusCode(405);
        given().when().get("/.well-known/other").then().assertThat().statusCode(404);
    }

    @Test
    void rootContainer() {
        given().when().get("/storage/").then().assertThat()
            .statusCode(200)
            .contentType("application/ld+json")
            .header("Link", notNullValue())
            .body("type", equalTo("Container"));
        final List<String> links = given().when().head("/storage/").then().assertThat()
            .statusCode(200)
            .extract().headers().getValues("Link");
        assertTrue(links.stream().anyMatch(l -> l.contains("/storage/description>") && l.contains("describedby")));
        assertTrue(links.stream().anyMatch(l -> l.contains("lws#storage")));
        assertTrue(links.stream().noneMatch(l -> l.contains("acl") || l.contains("rel=\"up\"")));
    }

    @Test
    void rootDescription() {
        given().when().get("/storage/description").then().assertThat().statusCode(200);
    }

    @Test
    void rootLinkset() {
        given().when().get("/storage/linkset").then().assertThat()
            .statusCode(200)
            .contentType(equalTo("application/linkset+json"))
            .body("linkset[0].anchor", endsWith("/storage/"))
            .body("linkset[0].describedby[0].href", endsWith("/storage/description"));
    }

    @Test
    void writeResources() {
        final String type = "<https://www.w3.org/ns/lws#Container>; rel=\"type\"";
        final String title = "<> <http://purl.org/dc/terms/title> \"A container\" .";
        given().header("Link", type).contentType("text/turtle").body(title).when().post("/storage/").then()
            .assertThat().statusCode(400);
        final String container = given().header("Link", type).when().post("/storage/").then().assertThat()
            .statusCode(201)
            .header("Location", matchesPattern(".*/storage/[0-9a-f-]{36}"))
            .extract().header("Location");
        given().contentType("text/turtle").body(title).when().put(container + "/description").then().assertThat()
            .statusCode(204);
        final String binary = given().contentType("text/plain").body("Some text").when().post(container).then()
            .assertThat()
            .statusCode(201)
            .header("Location", matchesPattern(".*/storage/[0-9a-f-]{36}"))
            .extract().header("Location");

        given().when().get("/storage/").then().assertThat().statusCode(200).body(containsString(container));
        final List<String> containerLinks = given().when().get(container).then().assertThat()
            .statusCode(200)
            .body(not(containsString("A container")), containsString(binary))
            .extract().headers().getValues("Link");
        given().when().get(container + "/description").then().assertThat()
            .statusCode(200)
            .body(containsString("A container"), not(containsString(binary)));
        assertTrue(containerLinks.stream().anyMatch(l -> l.contains("/storage/>") && l.contains("rel=\"up\"")));
        final List<String> binaryLinks = given().when().get(binary).then().assertThat()
            .statusCode(200)
            .contentType("text/plain")
            .body(equalTo("Some text"))
            .extract().headers().getValues("Link");
        assertTrue(binaryLinks.contains("<" + container + ">; rel=\"up\""));

        given().when().delete(container).then().assertThat().statusCode(409);
        given().header("Depth", "0").when().delete(container).then().assertThat().statusCode(409);
        given().header("Depth", "1").when().delete(container).then().assertThat().statusCode(400);
        given().when().delete(binary).then().assertThat().statusCode(204);
        given().when().get(binary).then().assertThat().statusCode(410);
        given().when().get(container).then().assertThat().statusCode(200).body(not(containsString(binary)));
        given().when().delete(container).then().assertThat().statusCode(204);
        given().when().post(container).then().assertThat().statusCode(410);
        given().when().delete("/storage/").then().assertThat().statusCode(405).header("Allow", containsString("POST"));
    }

    @Test
    void corsConditionalHeaders() {
        final String headers = "If-Match,If-None-Match,If-Modified-Since,If-Unmodified-Since";
        final String allowed = given().header("Origin", "https://app.example.com")
            .header("Access-Control-Request-Method", "PUT")
            .header("Access-Control-Request-Headers", headers)
            .when().options("/storage/").then().assertThat()
            .statusCode(200)
            .extract().header("Access-Control-Allow-Headers");
        assertNotNull(allowed);
        for (final String header : headers.split(",")) {
            assertTrue(allowed.contains(header), header);
        }
    }

    @Test
    void corsDepthHeader() {
        given().header("Origin", "https://app.example.com")
            .header("Access-Control-Request-Method", "DELETE")
            .header("Access-Control-Request-Headers", "Depth")
            .when().options("/storage/").then().assertThat()
            .statusCode(200)
            .header("Access-Control-Allow-Headers", containsString("Depth"));
    }

    @Test
    void changeResources() {
        final String turtle = "text/turtle";
        final String title = "<> <http://purl.org/dc/terms/title> ";
        final String type = "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\"";
        final String container = given().header("Link", type).when().post("/storage/").then().assertThat()
            .statusCode(201).extract().header("Location");
        given().contentType(turtle).body(title + "\"Container 1\" .").when().put(container + "/description").then()
            .assertThat().statusCode(204);
        final String utf8 = "text/turtle;charset=utf-8";
        final String document = given().contentType(utf8).body(title + "\"Text 1\" .").when().post(container).then()
            .assertThat().statusCode(201).extract().header("Location");
        final String binary = given().contentType("text/plain").body("Text 1").when().post(container).then()
            .assertThat().statusCode(201).extract().header("Location");

        // The server returns an RDF document exactly as the client wrote it
        final String etag = given().when().get(document).then().assertThat()
            .statusCode(200)
            .header("Content-Type", equalTo(utf8))
            .body(equalTo(title + "\"Text 1\" ."))
            .extract().header("ETag");
        given().accept("application/ld+json").when().get(document).then().assertThat().statusCode(406);
        given().header("If-Match", etag).contentType(turtle).body(title + "\"Text 2\" .").when().put(document).then()
            .assertThat().statusCode(204);
        given().header("If-Match", etag).contentType(turtle).body(title + "\"Text 3\" .").when().put(document).then()
            .assertThat().statusCode(412);
        final byte[] update = bytes("INSERT DATA { " + title + "\"Added\" }");
        given().contentType(SPARQL_UPDATE).body(update).when().patch(document).then().assertThat().statusCode(405);

        // The description of a document is separate from its content
        given().when().get(document + "/description").then().assertThat()
            .statusCode(200)
            .header("Accept-Patch", equalTo(SPARQL_UPDATE))
            .body(not(containsString("Text")));
        given().contentType(SPARQL_UPDATE).body(update).when().patch(document + "/description").then().assertThat()
            .statusCode(204);
        given().when().get(document + "/description").then().assertThat()
            .statusCode(200)
            .body(containsString("Added"));
        given().when().get(document).then().assertThat().statusCode(200).body(equalTo(title + "\"Text 2\" ."));

        // Other content and its description
        given().contentType(turtle).body(title + "\"Binary\" .").when().put(binary + "/description").then()
            .assertThat().statusCode(204);
        given().contentType("application/json").body("{}").when().put(binary).then().assertThat().statusCode(204);
        given().when().get(binary).then().assertThat()
            .statusCode(200)
            .contentType(ContentType.JSON)
            .body(equalTo("{}"));
        given().when().get(binary + "/description").then().assertThat()
            .statusCode(200)
            .body(containsString("Binary"));

        // The members of a container do not change with its description
        given().contentType(turtle).body(title + "\"Container 2\" .").when().put(container + "/description").then()
            .assertThat().statusCode(204);
        given().when().get(container).then().assertThat()
            .statusCode(200)
            .body(not(containsString("Container 2")), containsString(document), containsString(binary));
        given().when().get(container + "/description").then().assertThat()
            .statusCode(200)
            .body(containsString("Container 2"), not(containsString("Container 1")));
        given().contentType(SPARQL_UPDATE).body(bytes("INSERT DATA { " + title + "\"Root\" }")).when()
            .patch("/storage/description").then().assertThat().statusCode(204);
        given().when().get("/storage/description").then().assertThat()
            .statusCode(200)
            .body(containsString("Root"));
        given().contentType(SPARQL_UPDATE).body(bytes("DELETE DATA { " + title + "\"Root\" }")).when()
            .patch("/storage/description").then().assertThat().statusCode(204);

        // An update never creates or restores a resource
        given().when().delete(document).then().assertThat().statusCode(204);
        given().contentType(turtle).body(title + "\"Text 4\" .").when().put(document).then().assertThat()
            .statusCode(410);
        given().when().get(document).then().assertThat().statusCode(410);
        given().when().delete(binary).then().assertThat().statusCode(204);
        given().when().delete(container).then().assertThat().statusCode(204);
    }

    @Test
    void changeLinks() {
        final String type = "application/linkset+json";
        final String document = given().contentType("text/plain").body("Some text").when().post("/storage/").then()
            .assertThat().statusCode(201).extract().header("Location");
        final Response before = given().when().get(document + "/linkset").then().assertThat()
            .statusCode(200).extract().response();
        final String etag = before.header("ETag");
        final String links = before.asString();
        final String license = "https://example.com/license";
        final String changed = links.replace("\"up\":", "\"license\":[{\"href\":\"" + license
                + "\",\"title\":\"Une licence \u00e9crite\",\"x\":[\"1\"]}],\"up\":");
        given().header("If-Match", etag).contentType(type).body(bytes(changed)).when().put(document + "/linkset")
            .then().assertThat().statusCode(204);
        given().header("If-Match", etag).contentType(type).body(bytes(changed)).when().put(document + "/linkset")
            .then().assertThat().statusCode(412);

        final String newTag = given().when().get(document + "/linkset").then().assertThat()
            .statusCode(200)
            .header("ETag", not(equalTo(etag)))
            .body("linkset[0].anchor", equalTo(document))
            .body("linkset[0].license[0].href", equalTo(license))
            .body("linkset[0].license[0].title", equalTo("Une licence \u00e9crite"))
            .body("linkset[0].license[0].x[0]", equalTo("1"))
            .extract().header("ETag");
        final String header = "<" + license + ">; rel=\"license\"; title*=UTF-8''Une%20licence%20%C3%A9crite; x=\"1\"";
        assertTrue(given().when().get(document).then().assertThat().statusCode(200).body(equalTo("Some text"))
                .extract().headers().getValues("Link").contains(header));

        // The server manages the other links
        given().contentType(type).body(bytes(changed.replace("\"up\":", "\"other\":"))).when()
            .put(document + "/linkset").then().assertThat()
            .statusCode(409)
            .header("Link", containsString("constrainedBy"));

        // A patch changes individual links
        final String patch = "application/json-patch+json";
        given().header("If-Match", newTag).contentType(patch).body("[{\"op\":\"add\",\"path\":\"/linkset/0/author\","
                + "\"value\":[{\"href\":\"https://example.com/author\"}]}]").when().patch(document + "/linkset")
            .then().assertThat().statusCode(204);
        given().when().get(document + "/linkset").then().assertThat()
            .statusCode(200)
            .header("Accept-Patch", equalTo(patch))
            .body("linkset[0].license[0].href", equalTo(license))
            .body("linkset[0].author[0].href", equalTo("https://example.com/author"));
        given().contentType(patch).body("[{\"op\":\"remove\",\"path\":\"/linkset/0/author\"}]").when()
            .patch(document + "/linkset").then().assertThat().statusCode(204);

        // The links do not change with the description
        given().contentType("text/turtle").body("<> <http://purl.org/dc/terms/title> \"Text\" .").when()
            .put(document + "/description").then().assertThat().statusCode(204);
        given().header("If-None-Match", newTag).when().get(document + "/linkset").then().assertThat().statusCode(304);

        given().header("If-Match", newTag).contentType(type).body(bytes(links)).when().put(document + "/linkset")
            .then().assertThat().statusCode(204);
        given().when().get(document + "/linkset").then().assertThat()
            .statusCode(200)
            .header("ETag", equalTo(etag))
            .body(equalTo(links));
        given().when().get(document + "/description").then().assertThat().statusCode(200).body(containsString("Text"));
        given().when().delete(document).then().assertThat().statusCode(204);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/storage/acl", "/storage/timemap", "/%73torage/"})
    void noLdpResources(final String path) {
        given().urlEncodingEnabled(false).when().get(path).then().assertThat()
            .statusCode(404)
            .contentType("application/problem+json");
    }

    private static byte[] bytes(final String value) {
        // REST Assured only encodes strings for the media types that it knows
        return value.getBytes(UTF_8);
    }

    @Test
    void deleteSubtree() throws InterruptedException {
        final String parent = createContainer("/storage/");
        final String target = createContainer(parent);
        final String child = createContainer(target);
        final String member = given().contentType("text/plain").body("text").when().post(child).then().assertThat()
            .statusCode(201).extract().header("Location");
        final String etag = given().when().get(parent).header("ETag");
        final String targetEtag = given().when().get(target).header("ETag");

        given().header("Depth", "infinity").header("If-Match", etag).when().delete(target).then().assertThat()
            .statusCode(412)
            .contentType("application/problem+json");
        final String status = given().header("Depth", "infinity").header("If-Match", targetEtag).when().delete(target)
            .then().assertThat().statusCode(202).extract().header("Location");
        assertTrue(status.startsWith(parent.substring(0, parent.indexOf("storage/")) + "operations/"), status);

        // The request wakes the worker, so this does not wait for its schedule
        Response response = given().when().get(status);
        for (int i = 0; i < 300 && List.of("pending", "running").contains(response.path("state").toString()); i++) {
            Thread.sleep(100);
            response = given().when().get(status);
        }
        response.then().assertThat()
            .statusCode(200)
            .contentType(ContentType.JSON)
            .body("id", equalTo(status))
            .body("target", equalTo(target))
            .body("state", equalTo("succeeded"))
            .body("checked", equalTo(3))
            .body("deleted", equalTo(3))
            .body("finished", notNullValue())
            .body("error", nullValue());
        given().when().delete(status).then().assertThat().statusCode(405);
        given().when().get(status.substring(0, status.length() - 4) + "0000").then().assertThat().statusCode(404);
        for (final String url : List.of(target, child, member)) {
            given().when().get(url).then().assertThat().statusCode(410);
        }
        given().accept("application/json").when().get(parent).then().assertThat()
            .statusCode(200)
            .header("ETag", not(equalTo(etag)))
            .body("totalItems", equalTo(0));
    }

    private static String createContainer(final String parent) {
        return given().header("Link", "<https://www.w3.org/ns/lws#Container>; rel=\"type\"").when().post(parent).then()
            .assertThat().statusCode(201).extract().header("Location");
    }
}

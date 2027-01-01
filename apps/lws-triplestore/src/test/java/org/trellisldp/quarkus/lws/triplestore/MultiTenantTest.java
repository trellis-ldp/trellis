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
import static java.util.UUID.randomUUID;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.trellisldp.api.TrellisUtils.buildTrellisIdentifier;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.path.json.JsonPath;

import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;

import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.LDP;

@QuarkusTest
@TestProfile(MultiTenantTest.MultiTenant.class)
class MultiTenantTest {

    private static final String CONTAINER = "<http://www.w3.org/ns/ldp#BasicContainer>; rel=\"type\"";

    @Inject
    ResourceService resourceService;

    @Test
    void separateStorages() {
        final String first = createStorage();
        final String second = createStorage();

        given().redirects().follow(false).when().get("/" + first).then().assertThat()
            .statusCode(308)
            .header("Location", endsWith("/" + first + "/"));
        given().redirects().follow(false).when().post("/" + first).then().assertThat().statusCode(405);
        final JsonPath description = given().accept("application/cid").when().get("/" + first + "/").then()
            .assertThat().statusCode(200).extract().jsonPath();
        final String root = description.getString("service[0].serviceEndpoint");
        assertTrue(description.getString("id").endsWith("/" + first + "/"));
        assertTrue(root.endsWith("/" + first + "/storage/"));

        final String container = given().header("Link", CONTAINER).contentType("text/turtle").body("").when()
            .post(root).then().assertThat()
            .statusCode(201)
            .header("Location", startsWith(root))
            .extract().header("Location");
        final String resource = given().contentType("text/plain").body("Text").when().post(container).then()
            .assertThat()
            .statusCode(201)
            .header("Location", startsWith(root))
            .extract().header("Location");

        given().when().get(root).then().assertThat()
            .statusCode(200)
            .header("Allow", not(containsString("DELETE")))
            .body(containsString("\"" + container + "\""), not(containsString("\"" + container + "/\"")));
        final List<String> links = given().when().get(container).then().assertThat()
            .statusCode(200)
            .body(containsString("\"" + resource + "\""))
            .extract().headers().getValues("Link");
        assertTrue(links.contains("<" + root + ">; rel=\"up\""));
        assertTrue(links.contains("<" + description.getString("id") + ">; rel=\"https://www.w3.org/ns/lws#storage\""));
        given().when().get("/" + second + "/storage/").then().assertThat()
            .statusCode(200)
            .body(not(containsString(first)));
        given().when().get(resource.replace(first, second)).then().assertThat().statusCode(404);

        given().when().delete(resource).then().assertThat().statusCode(204);
        given().when().delete(container).then().assertThat().statusCode(204);
        given().when().delete(root).then().assertThat().statusCode(405);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/storage/", "/other/", "/other/storage/", "/5d3f3c52-5b0e-4c39-8a0c-0c1ad7f7a1d5",
        "/5d3f3c52-5b0e-4c39-8a0c-0c1ad7f7a1d5/", "/5d3f3c52-5b0e-4c39-8a0c-0c1ad7f7a1d5/storage/"})
    void missingStorages(final String path) {
        given().redirects().follow(false).when().get(path).then().assertThat().statusCode(404);
    }

    @Test
    void resourceMetadata() {
        final String metadata = "/.well-known/oauth-protected-resource";
        // The storage does not exist
        final String path = "/" + randomUUID() + "/storage/";
        given().when().get(metadata + path).then().assertThat()
            .statusCode(200)
            .body("resource", endsWith(path));
        given().when().get(metadata + "/storage/").then().assertThat().statusCode(404);
        given().when().get(metadata).then().assertThat().statusCode(404);
    }

    /**
     * Create a storage directly, because there is no admin API yet.
     */
    private String createStorage() {
        final String tenant = randomUUID().toString();
        resourceService.create(Metadata.builder(buildTrellisIdentifier(tenant + "/storage/"))
                .interactionModel(LDP.BasicContainer).build(), DatasetGraphFactory.create());
        return tenant;
    }

    public static class MultiTenant implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // The application that ran before this one still holds the lock on the default location
            return Map.of(
                    "trellis.lws.tenancy", "multi",
                    "trellis.triplestore.rdf-location", "target/data/multi-tenant-rdf");
        }
    }
}

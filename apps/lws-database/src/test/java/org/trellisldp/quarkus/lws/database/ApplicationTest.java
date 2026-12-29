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
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import jakarta.inject.Inject;

import java.net.URL;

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

    @ParameterizedTest
    @ValueSource(strings = {"/", "/storage/", "/storage/acl", "/?ext=acl"})
    void noLdpResources(final String path) {
        given().when().get(path).then().assertThat()
            .statusCode(404)
            .contentType("application/problem+json");
    }
}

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
package org.trellisldp.test;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.smallrye.jwt.algorithm.SignatureAlgorithm;
import io.smallrye.jwt.build.Jwt;
import io.smallrye.jwt.build.JwtClaimsBuilder;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.ObjectMapper;

/**
 * An authorization server for tests, which listens on a free local port.
 *
 * <p>Its introspection endpoint says that every token is valid, so a server that relies on it fails the tests.
 */
public class TestAuthorizationServer implements AutoCloseable {

    /** The well-known path of the metadata, without the path of the issuer. */
    public static final String METADATA_PATH = "/.well-known/lws-configuration";

    private static final String JWKS_PATH = "/jwks";
    private static final String INTROSPECTION_PATH = "/introspect";

    private final String keyId = UUID.randomUUID().toString();
    private final KeyPair keys = generateKeys();
    private final Map<String, String> documents;
    private final HttpServer server;
    private final String issuer;

    /**
     * Start the server.
     *
     * @param issuerPath the path of the issuer identifier, which may be empty
     * @throws IOException if the server cannot start
     */
    public TestAuthorizationServer(final String issuerPath) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        issuer = getUrl() + issuerPath;
        final ObjectMapper mapper = new ObjectMapper();
        documents = Map.of(
            METADATA_PATH + issuerPath, mapper.writeValueAsString(Map.of(
                    "issuer", issuer,
                    "jwks_uri", getUrl() + JWKS_PATH,
                    "token_endpoint", getUrl() + "/token",
                    "introspection_endpoint", getUrl() + INTROSPECTION_PATH)),
            JWKS_PATH, mapper.writeValueAsString(Map.of("keys", List.of(getPublicKey()))),
            INTROSPECTION_PATH, mapper.writeValueAsString(Map.of(
                    "active", true,
                    "iss", issuer,
                    "sub", "https://id.example/introspected")));
        server.createContext("/", this::handle);
        server.start();
    }

    /**
     * Get the URL of this server.
     *
     * @return the URL, without a trailing slash
     */
    public final String getUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /**
     * Get the issuer identifier.
     *
     * @return the issuer identifier
     */
    public String getIssuer() {
        return issuer;
    }

    /**
     * Create the claims of a valid token.
     *
     * @param agent the agent
     * @param audience the audience, which is the URL of a storage
     * @return the claims
     */
    public JwtClaimsBuilder createClaims(final String agent, final String audience) {
        return Jwt.issuer(issuer).subject(agent).audience(audience)
            .claim("client_id", "https://client.example/");
    }

    /**
     * Sign claims with the key of this server.
     *
     * @param claims the claims
     * @return the token
     */
    public String sign(final JwtClaimsBuilder claims) {
        return claims.jws().type("at+jwt").keyId(keyId).algorithm(SignatureAlgorithm.RS256).sign(keys.getPrivate());
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private Map<String, String> getPublicKey() {
        final RSAPublicKey key = (RSAPublicKey) keys.getPublic();
        return Map.of("kty", "RSA", "use", "sig", "alg", "RS256", "kid", keyId, "n", encode(key.getModulus()),
                "e", encode(key.getPublicExponent()));
    }

    private void handle(final HttpExchange exchange) throws IOException {
        try (exchange) {
            final String content = documents.get(exchange.getRequestURI().getPath());
            if (content == null) {
                exchange.sendResponseHeaders(404, -1);
            } else {
                final byte[] body = content.getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        }
    }

    private static KeyPair generateKeys() {
        try {
            final KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (final NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String encode(final BigInteger value) {
        final byte[] bytes = value.toByteArray();
        // The sign bit can add a zero byte, which is not part of the value in a JSON Web Key
        final int offset = bytes.length > 1 && bytes[0] == 0 ? 1 : 0;
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(Arrays.copyOfRange(bytes, offset, bytes.length));
    }
}

package ru.yandex.practicum.payment.controller;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import ru.yandex.practicum.payment.PaymentPostgresTest;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class JwtSecurityIntegrationTest extends PaymentPostgresTest {

    private static final String ISSUER =
            "http://test-keycloak/realms/mymarket";

    private static final String AUDIENCE = "payment-service";
    private static final String CLIENT_ID = "market-app";

    private static final RSAKey TRUSTED_KEY = generateKey();
    private static final RSAKey UNTRUSTED_KEY = generateKey();

    private static final HttpServer JWK_SERVER = startJwkServer();

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.issuer-uri",
                () -> ISSUER
        );

        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:"
                        + JWK_SERVER.getAddress().getPort()
                        + "/certs"
        );
    }

    @AfterAll
    static void stopJwkServer() {
        JWK_SERVER.stop(0);
    }

    @Test
    void validToken_shouldAllowAccessToBalance() throws JOSEException {
        assertBalance(createToken(TokenScenario.VALID), 1000);
    }

    @Test
    void validToken_shouldAllowPayment() throws JOSEException {
        String token = createToken(TokenScenario.VALID);

        pay(token)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.success").isEqualTo(true)
                .jsonPath("$.balance").isEqualTo(700);

        assertBalance(token, 700);
    }

    @Test
    void missingToken_shouldRejectAccess() {
        client.get()
                .uri("/api/balance?userId=" + USER_ID)
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void malformedToken_shouldRejectAccess() {
        client.get()
                .uri("/api/balance?userId=" + USER_ID)
                .headers(headers ->
                        headers.setBearerAuth("invalid-jwt"))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @ParameterizedTest
    @EnumSource(
            value = TokenScenario.class,
            names = "VALID",
            mode = EnumSource.Mode.EXCLUDE
    )
    void invalidToken_shouldRejectAccessAndPreventPayment(
            TokenScenario scenario
    ) throws JOSEException {

        String invalidToken = createToken(scenario);

        client.get()
                .uri("/api/balance?userId=" + USER_ID)
                .headers(headers ->
                        headers.setBearerAuth(invalidToken))
                .exchange()
                .expectStatus().isUnauthorized();

        pay(invalidToken)
                .expectStatus().isUnauthorized();

        // Запрещённый запрос не должен списывать деньги.
        assertBalance(createToken(TokenScenario.VALID), 1000);
    }

    private WebTestClient.ResponseSpec pay(String token) {
        return client.post()
                .uri("/api/payments")
                .headers(headers ->
                        headers.setBearerAuth(token))
                .bodyValue(Map.of(
                        "userId", USER_ID,
                        "purchaseId", UUID.randomUUID().toString(),
                        "amount", 300
                ))
                .exchange();
    }

    private void assertBalance(String token, long expected) {
        client.get()
                .uri("/api/balance?userId=" + USER_ID)
                .headers(headers ->
                        headers.setBearerAuth(token))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(expected);
    }

    private static String createToken(
            TokenScenario scenario
    ) throws JOSEException {

        Instant now = Instant.now();

        var claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject("service-account-market-app")
                .audience(List.of(AUDIENCE))
                .claim("azp", CLIENT_ID)
                .issueTime(Date.from(now.minusSeconds(10)))
                .notBeforeTime(Date.from(now.minusSeconds(10)))
                .expirationTime(Date.from(now.plusSeconds(290)))
                .jwtID(UUID.randomUUID().toString());

        switch (scenario) {
            case EXPIRED -> {
                claims.issueTime(Date.from(now.minusSeconds(600)));
                claims.notBeforeTime(Date.from(now.minusSeconds(600)));
                claims.expirationTime(Date.from(now.minusSeconds(300)));
            }

            case WRONG_ISSUER ->
                    claims.issuer("http://untrusted-issuer");

            case WRONG_AUDIENCE ->
                    claims.audience(List.of("another-service"));

            case MISSING_AUDIENCE ->
                    claims.claim("aud", null);

            case WRONG_CLIENT ->
                    claims.claim("azp", "another-client");

            case MISSING_CLIENT ->
                    claims.claim("azp", null);

            case VALID, WRONG_SIGNATURE -> {
                // Остальные claims остаются корректными.
            }

            case NOT_YET_VALID -> {
                claims.issueTime(Date.from(now.plusSeconds(300)));
                claims.notBeforeTime(Date.from(now.plusSeconds(300)));
                claims.expirationTime(Date.from(now.plusSeconds(600)));
            }

            case EXCESSIVE_LIFETIME ->
                    claims.expirationTime(Date.from(now.plusSeconds(291)));

            case MISSING_ISSUED_AT ->
                    claims.claim("iat", null);

            case MISSING_EXPIRATION ->
                    claims.claim("exp", null);

            case ZERO_LIFETIME ->
                    claims.expirationTime(Date.from(now.minusSeconds(10)));

            case NEGATIVE_LIFETIME ->
                    claims.expirationTime(Date.from(now.minusSeconds(20)));
        }

        RSAKey signingKey =
                scenario == TokenScenario.WRONG_SIGNATURE
                        ? UNTRUSTED_KEY
                        : TRUSTED_KEY;

        var header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT)
                .keyID(TRUSTED_KEY.getKeyID())
                .build();

        var jwt = new SignedJWT(header, claims.build());

        jwt.sign(new RSASSASigner(signingKey));

        return jwt.serialize();
    }

    private static RSAKey generateKey() {
        try {
            return new RSAKeyGenerator(2048)
                    .keyID(UUID.randomUUID().toString())
                    .generate();
        } catch (JOSEException exception) {
            throw new IllegalStateException(
                    "Failed to generate test RSA key", exception);
        }
    }

    private static HttpServer startJwkServer() {
        try {
            HttpServer server = HttpServer.create(
                    new InetSocketAddress("127.0.0.1", 0),
                    0
            );

            byte[] response = new JWKSet(TRUSTED_KEY.toPublicJWK())
                    .toString()
                    .getBytes(StandardCharsets.UTF_8);

            server.createContext("/certs", exchange -> {
                try {
                    exchange.getResponseHeaders().set(
                            "Content-Type", "application/json");

                    exchange.sendResponseHeaders(
                            200, response.length);

                    try (var output = exchange.getResponseBody()) {
                        output.write(response);
                    }
                } finally {
                    exchange.close();
                }
            });

            server.start();

            return server;

        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Failed to start test JWK server", exception);
        }
    }

    private enum TokenScenario {
        VALID,
        WRONG_SIGNATURE,
        EXPIRED,
        NOT_YET_VALID,
        WRONG_ISSUER,
        WRONG_AUDIENCE,
        MISSING_AUDIENCE,
        WRONG_CLIENT,
        MISSING_CLIENT,
        EXCESSIVE_LIFETIME,
        MISSING_ISSUED_AT,
        MISSING_EXPIRATION,
        ZERO_LIFETIME,
        NEGATIVE_LIFETIME
    }
}
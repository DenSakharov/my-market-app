package ru.yandex.practicum.mymarket.service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.client.InMemoryReactiveOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.PaymentClientConfig;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentOAuth2IntegrationTest {

    private static final String REGISTRATION_ID = "payment";
    private static final String CLIENT_ID = "market-app";
    private static final String CLIENT_SECRET = "test-secret";

    private static final Long USER_ID = 1L;

    private static final Duration TIMEOUT =
            Duration.ofSeconds(10);

    private HttpServer server;

    private ClientRegistration registration;

    private InMemoryReactiveOAuth2AuthorizedClientService
            authorizedClientService;

    private PaymentClientService paymentClientService;

    private final AtomicInteger tokenRequests =
            new AtomicInteger();

    private final AtomicInteger paymentRequests =
            new AtomicInteger();

    private final AtomicBoolean tokenEndpointAvailable =
            new AtomicBoolean(true);

    private final AtomicReference<String> lastAuthorization =
            new AtomicReference<>();

    private final AtomicReference<String> tokenRequestBody =
            new AtomicReference<>();

    private final AtomicReference<String> tokenAuthorization =
            new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext("/oauth/token", exchange -> {
            int requestNumber = tokenRequests.incrementAndGet();

            tokenAuthorization.set(
                    exchange.getRequestHeaders()
                            .getFirst("Authorization"));

            tokenRequestBody.set(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
            ));

            if (!tokenEndpointAvailable.get()) {
                respond(exchange, 503, """
                        {
                          "error": "temporarily_unavailable"
                        }
                        """);

                return;
            }

            respond(exchange, 200, """
                    {
                      "access_token": "access-token-%d",
                      "token_type": "Bearer",
                      "expires_in": 300
                    }
                    """.formatted(requestNumber));
        });

        server.createContext("/api/balance", exchange -> {
            paymentRequests.incrementAndGet();

            lastAuthorization.set(
                    exchange.getRequestHeaders()
                            .getFirst("Authorization"));

            respond(exchange, 200, """
                    {"balance": 1000}
                    """);
        });

        server.start();

        String baseUrl = "http://127.0.0.1:"
                + server.getAddress().getPort();

        registration = ClientRegistration
                .withRegistrationId(REGISTRATION_ID)
                .clientId(CLIENT_ID)
                .clientSecret(CLIENT_SECRET)
                .clientAuthenticationMethod(
                        ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(
                        AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri(baseUrl + "/oauth/token")
                .build();

        var registrations =
                new InMemoryReactiveClientRegistrationRepository(
                        registration);

        authorizedClientService =
                new InMemoryReactiveOAuth2AuthorizedClientService(
                        registrations);

        var config = new PaymentClientConfig();

        var manager = config.paymentAuthorizedClientManager(
                registrations,
                authorizedClientService
        );

        var paymentApi = config.paymentApi(baseUrl, manager);

        paymentClientService = new PaymentClientService(
                paymentApi,
                Duration.ofSeconds(3)
        );
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void firstRequest_shouldObtainAccessToken() {
        assertBalance();

        assertThat(tokenRequests.get()).isEqualTo(1);
        assertThat(paymentRequests.get()).isEqualTo(1);

        assertThat(lastAuthorization.get())
                .isEqualTo("Bearer access-token-1");

        assertThat(tokenRequestBody.get())
                .contains("grant_type=client_credentials")
                .doesNotContain("refresh_token");

        String credentials = Base64.getEncoder()
                .encodeToString(
                        (CLIENT_ID + ":" + CLIENT_SECRET)
                                .getBytes(StandardCharsets.UTF_8));

        assertThat(tokenAuthorization.get())
                .isEqualTo("Basic " + credentials);

        OAuth2AuthorizedClient savedClient =
                authorizedClientService
                        .<OAuth2AuthorizedClient>loadAuthorizedClient(
                                REGISTRATION_ID,
                                CLIENT_ID)
                        .block(TIMEOUT);

        assertThat(savedClient).isNotNull();

        assertThat(savedClient.getAccessToken().getTokenValue())
                .isEqualTo("access-token-1");
    }

    @Test
    void repeatedRequests_shouldReuseAccessToken() {
        for (int i = 0; i < 5; i++) {
            assertBalance();

            assertThat(lastAuthorization.get())
                    .isEqualTo("Bearer access-token-1");
        }

        assertThat(tokenRequests.get()).isEqualTo(1);
        assertThat(paymentRequests.get()).isEqualTo(5);
    }

    @Test
    void validCachedToken_shouldNotRequestNewToken() {
        saveCachedToken(180);

        assertBalance();

        assertThat(tokenRequests.get()).isZero();
        assertThat(paymentRequests.get()).isEqualTo(1);

        assertThat(lastAuthorization.get())
                .isEqualTo("Bearer cached-token");
    }

    @ParameterizedTest
    @ValueSource(longs = {30, -120})
    void expiringOrExpiredToken_shouldObtainNewToken(
            long expiresInSeconds
    ) {
        saveCachedToken(expiresInSeconds);

        assertBalance();

        assertThat(tokenRequests.get()).isEqualTo(1);
        assertThat(paymentRequests.get()).isEqualTo(1);

        assertThat(lastAuthorization.get())
                .isEqualTo("Bearer access-token-1");

        // Новый токен также должен переиспользоваться.
        assertBalance();

        assertThat(tokenRequests.get()).isEqualTo(1);
        assertThat(paymentRequests.get()).isEqualTo(2);
    }

    @Test
    void unavailableTokenEndpoint_shouldNotCallPaymentService() {
        saveCachedToken(-120);

        tokenEndpointAvailable.set(false);

        StepVerifier.create(
                        paymentClientService.getBalance(USER_ID))
                .expectError()
                .verify(TIMEOUT);

        assertThat(tokenRequests.get()).isEqualTo(1);
        assertThat(paymentRequests.get()).isZero();
        assertThat(lastAuthorization.get()).isNull();

        // OAuth2-сервер снова доступен.
        tokenEndpointAvailable.set(true);

        assertBalance();

        assertThat(tokenRequests.get()).isEqualTo(2);
        assertThat(paymentRequests.get()).isEqualTo(1);

        assertThat(lastAuthorization.get())
                .isEqualTo("Bearer access-token-2");
    }

    @Test
    void unavailableTokenEndpoint_shouldNotAffectValidCachedToken() {
        saveCachedToken(180);

        tokenEndpointAvailable.set(false);

        assertBalance();

        assertThat(tokenRequests.get()).isZero();
        assertThat(paymentRequests.get()).isEqualTo(1);

        assertThat(lastAuthorization.get())
                .isEqualTo("Bearer cached-token");
    }

    private void saveCachedToken(long expiresInSeconds) {
        Instant now = Instant.now();

        var token = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "cached-token",
                now.minusSeconds(600),
                now.plusSeconds(expiresInSeconds)
        );

        var authorizedClient = new OAuth2AuthorizedClient(
                registration,
                CLIENT_ID,
                token
        );

        authorizedClientService
                .saveAuthorizedClient(
                        authorizedClient,
                        new org.springframework.security
                                .authentication.UsernamePasswordAuthenticationToken(
                                CLIENT_ID,
                                null
                        )
                )
                .block(TIMEOUT);
    }

    private void assertBalance() {
        StepVerifier.create(
                        paymentClientService.getBalance(USER_ID))
                .assertNext(balance ->
                        assertThat(balance)
                                .isEqualByComparingTo("1000"))
                .verifyComplete();
    }

    private void respond(
            HttpExchange exchange,
            int status,
            String body
    ) throws IOException {

        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", "application/json");

        exchange.sendResponseHeaders(status, bytes.length);

        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        } finally {
            exchange.close();
        }
    }
}
package ru.yandex.practicum.mymarket.service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.databind.ObjectMapper;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.PaymentClientConfig;

import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import reactor.core.publisher.Mono;

import static org.mockito.Mockito.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentClientServiceIntegrationTest {

    private HttpServer server;
    private PaymentClientService paymentClientService;

    private static final Long USER_ID = 1L;
    private static final UUID PURCHASE_ID = UUID.randomUUID();
    private static final BigDecimal PAYMENT_AMOUNT = BigDecimal.valueOf(300);

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        server.start();

        var baseUrl = "http://127.0.0.1:"
                + server.getAddress().getPort();

        var manager = mock(ReactiveOAuth2AuthorizedClientManager.class);
        var authorizedClient = mock(OAuth2AuthorizedClient.class);

        var token = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "test-access-token",
                java.time.Instant.now(),
                java.time.Instant.now().plusSeconds(300)
        );

        when(authorizedClient.getAccessToken()).thenReturn(token);
        when(manager.authorize(any()))
                .thenReturn(Mono.just(authorizedClient));

        var paymentApi = new PaymentClientConfig()
                .paymentApi(baseUrl, manager);

        paymentClientService =
                new PaymentClientService(
                        paymentApi,
                        Duration.ofSeconds(3)
                );
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void getBalance_shouldReturnBalanceFromPaymentService() {
        server.createContext("/api/balance", exchange ->
                respond(exchange, 200, """
                        {"balance": 1000}
                        """));

        StepVerifier.create(paymentClientService.getBalance(USER_ID))
                .assertNext(balance -> assertThat(balance)
                        .isEqualByComparingTo("1000"))
                .verifyComplete();
    }

    @Test
    void makePayment_shouldSendAmountAndReturnResponse() throws IOException {
        var requestBody = new AtomicReference<String>();
        var requestMethod = new AtomicReference<String>();
        var authorization = new AtomicReference<String>();

        server.createContext("/api/payments", exchange -> {
            requestMethod.set(exchange.getRequestMethod());
            authorization.set(
                    exchange.getRequestHeaders().getFirst("Authorization")
            );

            requestBody.set(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8));

            respond(exchange, 200, """
                    {"success": true, "balance": 700}
                    """);
        });

        StepVerifier.create(
                        paymentClientService.makePayment(USER_ID, PURCHASE_ID, PAYMENT_AMOUNT))
                .assertNext(response -> {
                    assertThat(response.getSuccess()).isTrue();
                    assertThat(response.getBalance())
                            .isEqualByComparingTo("700");
                })
                .verifyComplete();

        assertThat(requestMethod.get()).isEqualTo("POST");
        assertThat(authorization.get())
                .isEqualTo("Bearer test-access-token");

        var json = new ObjectMapper().readTree(requestBody.get());

        assertThat(json.get("userId").asLong()).isEqualTo(USER_ID);

        assertThat(json.get("purchaseId").asText())
                .isEqualTo(PURCHASE_ID.toString());

        assertThat(json.get("amount").decimalValue())
                .isEqualByComparingTo(PAYMENT_AMOUNT);
    }

    @Test
    void makePayment_shouldHandleInsufficientFunds() {
        server.createContext("/api/payments", exchange ->
                respond(exchange, 409, """
                        {"message": "Insufficient funds"}
                        """));

        StepVerifier.create(
                        paymentClientService.makePayment(USER_ID, PURCHASE_ID, PAYMENT_AMOUNT))
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                exception -> assertThat(
                                        exception.getStatusCode())
                                        .isEqualTo(HttpStatus.CONFLICT)))
                .verify();
    }

    @Test
    void makePayment_shouldHandleServerError() {
        server.createContext("/api/payments", exchange ->
                respond(exchange, 500, """
                        {"message": "Internal server error"}
                        """));

        StepVerifier.create(
                        paymentClientService.makePayment(USER_ID, PURCHASE_ID, PAYMENT_AMOUNT))
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                exception -> assertThat(
                                        exception.getStatusCode())
                                        .isEqualTo(
                                                HttpStatus.SERVICE_UNAVAILABLE)))
                .verify();
    }

    @Test
    void makePayment_shouldHandleUnavailableService() {
        server.stop(0);

        StepVerifier.create(
                        paymentClientService.makePayment(USER_ID, PURCHASE_ID, PAYMENT_AMOUNT))
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                exception -> assertThat(
                                        exception.getStatusCode())
                                        .isEqualTo(
                                                HttpStatus.SERVICE_UNAVAILABLE)))
                .verify();
    }

    @ParameterizedTest
    @EnumSource(
            value = HttpStatus.class,
            names = {"BAD_REQUEST", "UNPROCESSABLE_ENTITY"}
    )
    void makePayment_shouldPreserveClientErrorStatus(HttpStatus status) {
        // Arrange
        server.createContext("/api/payments", exchange ->
                respond(exchange, status.value(), """
                    {"message": "Invalid payment request"}
                    """));

        // Act & Assert
        StepVerifier.create(
                        paymentClientService.makePayment(USER_ID, PURCHASE_ID,
                                PAYMENT_AMOUNT))
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                exception -> assertThat(
                                        exception.getStatusCode())
                                        .isEqualTo(status)))
                .verify();
    }

    private void respond(
            HttpExchange exchange,
            int status,
            String body
    ) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", "application/json");

        exchange.sendResponseHeaders(status, bytes.length);

        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
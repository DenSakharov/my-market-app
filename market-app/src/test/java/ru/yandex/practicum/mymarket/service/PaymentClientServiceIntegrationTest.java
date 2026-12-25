package ru.yandex.practicum.mymarket.service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.PaymentClientConfig;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentClientServiceIntegrationTest {

    private HttpServer server;
    private PaymentClientService paymentClientService;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        server.start();

        var baseUrl = "http://127.0.0.1:"
                + server.getAddress().getPort();

        var paymentApi = new PaymentClientConfig()
                .paymentApi(baseUrl);

        paymentClientService =
                new PaymentClientService(paymentApi);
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

        StepVerifier.create(paymentClientService.getBalance())
                .assertNext(balance -> assertThat(balance)
                        .isEqualByComparingTo("1000"))
                .verifyComplete();
    }

    @Test
    void makePayment_shouldSendAmountAndReturnResponse() {
        var requestBody = new AtomicReference<String>();
        var requestMethod = new AtomicReference<String>();

        server.createContext("/api/payments", exchange -> {
            requestMethod.set(exchange.getRequestMethod());

            requestBody.set(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8));

            respond(exchange, 200, """
                    {"success": true, "balance": 700}
                    """);
        });

        StepVerifier.create(paymentClientService.makePayment(
                        BigDecimal.valueOf(300)))
                .assertNext(response -> {
                    assertThat(response.getSuccess()).isTrue();
                    assertThat(response.getBalance())
                            .isEqualByComparingTo("700");
                })
                .verifyComplete();

        assertThat(requestMethod.get()).isEqualTo("POST");

        assertThat(requestBody.get())
                .matches("\\s*\\{\\s*\"amount\"\\s*:\\s*300\\s*}\\s*");
    }

    @Test
    void makePayment_shouldHandleInsufficientFunds() {
        server.createContext("/api/payments", exchange ->
                respond(exchange, 409, """
                        {"message": "Insufficient funds"}
                        """));

        StepVerifier.create(paymentClientService.makePayment(
                        BigDecimal.valueOf(1500)))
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

        StepVerifier.create(paymentClientService.makePayment(
                        BigDecimal.valueOf(300)))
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

        StepVerifier.create(paymentClientService.makePayment(
                        BigDecimal.valueOf(300)))
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                exception -> assertThat(
                                        exception.getStatusCode())
                                        .isEqualTo(
                                                HttpStatus.SERVICE_UNAVAILABLE)))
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
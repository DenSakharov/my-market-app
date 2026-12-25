package ru.yandex.practicum.payment.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.util.ReflectionTestUtils;
import ru.yandex.practicum.payment.service.PaymentService;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicReference;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "payment.initial-balance=1000"
)
class PaymentControllerTest {

    @Autowired
    private WebTestClient client;

    @Autowired
    private PaymentService paymentService;

    @BeforeEach
    void resetBalance() {
        ReflectionTestUtils.setField(
                paymentService,
                "balance",
                new AtomicReference<>(BigDecimal.valueOf(1000))
        );
    }

    @Test
    void getBalance_shouldReturnCurrentBalance() {
        client.get()
                .uri("/api/balance")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(1000);
    }

    @Test
    void makePayment_shouldDecreaseBalance() {
        client.post()
                .uri("/api/payments")
                .header("Content-Type", "application/json")
                .bodyValue("""
                        {"amount": 300}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.success").isEqualTo(true)
                .jsonPath("$.balance").isEqualTo(700);
    }

    @Test
    void makePayment_shouldReturnConflictWhenInsufficientFunds() {
        client.post()
                .uri("/api/payments")
                .header("Content-Type", "application/json")
                .bodyValue("""
                        {"amount": 1500}
                        """)
                .exchange()
                .expectStatus().isEqualTo(409);

        client.get()
                .uri("/api/balance")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(1000);
    }

    @Test
    void makePayment_shouldRejectInvalidAmount() {
        client.post()
                .uri("/api/payments")
                .header("Content-Type", "application/json")
                .bodyValue("""
                        {"amount": -100}
                        """)
                .exchange()
                .expectStatus().isBadRequest();
    }
}
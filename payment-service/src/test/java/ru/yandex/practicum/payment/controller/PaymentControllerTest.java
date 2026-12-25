package ru.yandex.practicum.payment.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "payment.initial-balance=1000"
)
@DirtiesContext(
        classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD
)
class PaymentControllerTest {

    @Autowired
    private WebTestClient client;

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
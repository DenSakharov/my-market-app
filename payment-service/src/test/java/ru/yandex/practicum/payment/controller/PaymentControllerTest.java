package ru.yandex.practicum.payment.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;
import ru.yandex.practicum.payment.PaymentPostgresTest;

import java.util.Map;
import java.util.UUID;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class PaymentControllerTest extends PaymentPostgresTest {

    @Autowired
    private WebTestClient client;

    @Test
    void getBalance_shouldReturnCurrentBalance() {
        assertBalance(1000);
    }

    @Test
    void makePayment_shouldDecreaseBalance() {
        pay(UUID.randomUUID(), 300)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.success").isEqualTo(true)
                .jsonPath("$.balance").isEqualTo(700);

        assertBalance(700);
    }

    @Test
    void makePayment_shouldReturnConflictWhenInsufficientFunds() {
        pay(UUID.randomUUID(), 1500)
                .expectStatus().isEqualTo(409);

        assertBalance(1000);
    }

    @Test
    void makePayment_shouldRejectInvalidAmount() {
        pay(UUID.randomUUID(), -100)
                .expectStatus().isBadRequest();

        assertBalance(1000);
    }

    @Test
    void repeatedPayment_shouldNotChargeTwice() {
        UUID purchaseId = UUID.randomUUID();

        pay(purchaseId, 300)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(700);

        pay(purchaseId, 300)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(700);

        assertBalance(700);
    }

    @Test
    void repeatedPayment_shouldRejectDifferentAmount() {
        UUID purchaseId = UUID.randomUUID();

        pay(purchaseId, 300)
                .expectStatus().isOk();

        pay(purchaseId, 500)
                .expectStatus().isEqualTo(422);

        assertBalance(700);
    }

    @Test
    void makePayment_shouldRejectMissingPurchaseId() {
        client.post()
                .uri("/api/payments")
                .header("Content-Type", "application/json")
                .bodyValue(Map.of("amount", 300))
                .exchange()
                .expectStatus().isBadRequest();

        assertBalance(1000);
    }

    private WebTestClient.ResponseSpec pay(
            UUID purchaseId,
            long amount
    ) {
        return client.post()
                .uri("/api/payments")
                .header("Content-Type", "application/json")
                .bodyValue(Map.of(
                        "purchaseId", purchaseId.toString(),
                        "amount", amount
                ))
                .exchange();
    }

    private void assertBalance(long expected) {
        client.get()
                .uri("/api/balance")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(expected);
    }
}
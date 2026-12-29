package ru.yandex.practicum.payment.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.payment.PaymentPostgresTest;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class PaymentServiceTest extends PaymentPostgresTest {

    @Autowired
    private PaymentService paymentService;

    @Test
    void getBalance_shouldReturnInitialBalance() {
        assertBalance(1000);
    }

    @Test
    void makePayment_shouldDecreaseBalance() {
        StepVerifier.create(paymentService.makePayment(USER_ID,
                        UUID.randomUUID(),
                        BigDecimal.valueOf(300)))
                .assertNext(balance -> assertThat(balance)
                        .isEqualByComparingTo("700"))
                .verifyComplete();

        assertBalance(700);
    }

    @Test
    void makePayment_shouldAllowFullBalancePayment() {
        StepVerifier.create(paymentService.makePayment(USER_ID,
                        UUID.randomUUID(),
                        BigDecimal.valueOf(1000)))
                .assertNext(balance -> assertThat(balance)
                        .isEqualByComparingTo("0"))
                .verifyComplete();

        assertBalance(0);
    }

    @Test
    void makePayment_shouldRejectInsufficientFunds() {
        assertError(
                paymentService.makePayment(USER_ID,
                        UUID.randomUUID(),
                        BigDecimal.valueOf(1500)),
                HttpStatus.CONFLICT
        );

        assertBalance(1000);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -100})
    void makePayment_shouldRejectInvalidAmount(long amount) {
        assertError(
                paymentService.makePayment(USER_ID,
                        UUID.randomUUID(),
                        BigDecimal.valueOf(amount)),
                HttpStatus.BAD_REQUEST
        );

        assertBalance(1000);
    }

    @Test
    void repeatedPayment_shouldNotChargeTwice() {
        UUID purchaseId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(300);

        StepVerifier.create(
                        paymentService.makePayment(USER_ID, purchaseId, amount)
                                .then(paymentService.makePayment(USER_ID,
                                        purchaseId, amount)))
                .assertNext(balance -> assertThat(balance)
                        .isEqualByComparingTo("700"))
                .verifyComplete();

        assertBalance(700);
    }

    @Test
    void repeatedPayment_shouldRejectDifferentAmount() {
        UUID purchaseId = UUID.randomUUID();

        assertError(
                paymentService.makePayment(USER_ID,
                                purchaseId, BigDecimal.valueOf(300))
                        .then(paymentService.makePayment(USER_ID,
                                purchaseId, BigDecimal.valueOf(500))),
                HttpStatus.UNPROCESSABLE_ENTITY
        );

        assertBalance(700);
    }

    @Test
    void concurrentSamePayment_shouldChargeOnlyOnce() {
        UUID purchaseId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(300);

        StepVerifier.create(
                        Flux.range(0, 2)
                                .flatMap(i -> paymentService.makePayment(USER_ID,
                                        purchaseId, amount))
                                .collectList())
                .assertNext(results -> {
                    assertThat(results).hasSize(2);
                    assertThat(results).allSatisfy(balance ->
                            assertThat(balance)
                                    .isEqualByComparingTo("700"));
                })
                .verifyComplete();

        assertBalance(700);
    }

    @Test
    void concurrentPayments_shouldNotOverdrawBalance() {
        BigDecimal amount = BigDecimal.valueOf(700);

        StepVerifier.create(
                        Flux.range(0, 2)
                                .flatMap(i -> paymentService.makePayment(USER_ID,
                                                UUID.randomUUID(), amount)
                                        .map(balance -> true)
                                        .onErrorResume(
                                                ResponseStatusException.class,
                                                ex -> {
                                                    assertThat(ex.getStatusCode())
                                                            .isEqualTo(HttpStatus.CONFLICT);
                                                    return Mono.just(false);
                                                }))
                                .collectList())
                .assertNext(results -> assertThat(results)
                        .containsExactlyInAnyOrder(true, false))
                .verifyComplete();

        assertBalance(300);
    }

    @Test
    void repeatedFailedPayment_shouldReturnPreviousFailure() {
        UUID purchaseId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(1500);

        assertError(
                paymentService.makePayment(USER_ID, purchaseId, amount),
                HttpStatus.CONFLICT
        );

        assertError(
                paymentService.makePayment(USER_ID, purchaseId, amount),
                HttpStatus.CONFLICT
        );

        assertBalance(1000);
    }


    @Test
    void makePayment_shouldNotAffectAnotherUserBalance() {
        StepVerifier.create(paymentService.makePayment(
                        USER_ID, UUID.randomUUID(),
                        BigDecimal.valueOf(300)))
                .expectNextMatches(balance ->
                        balance.compareTo(BigDecimal.valueOf(700)) == 0)
                .verifyComplete();

        assertBalance(700);

        StepVerifier.create(paymentService.getBalance(SECOND_USER_ID))
                .expectNextMatches(balance ->
                        balance.compareTo(BigDecimal.valueOf(1000)) == 0)
                .verifyComplete();
    }

    @Test
    void repeatedPayment_shouldRejectDifferentUser() {
        UUID purchaseId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(300);

        assertError(
                paymentService.makePayment(USER_ID, purchaseId, amount)
                        .then(paymentService.makePayment(
                                SECOND_USER_ID, purchaseId, amount)),
                HttpStatus.UNPROCESSABLE_ENTITY
        );

        assertBalance(700);

        StepVerifier.create(paymentService.getBalance(SECOND_USER_ID))
                .expectNextMatches(balance ->
                        balance.compareTo(BigDecimal.valueOf(1000)) == 0)
                .verifyComplete();
    }

    @Test
    void concurrentSamePurchaseForDifferentUsers_shouldChargeOnlyOne() {
        UUID purchaseId = UUID.randomUUID();
        BigDecimal amount = BigDecimal.valueOf(300);

        StepVerifier.create(
                        Flux.just(USER_ID, SECOND_USER_ID)
                                .flatMap(userId ->
                                        paymentService.makePayment(
                                                        userId, purchaseId, amount)
                                                .map(balance -> true)
                                                .onErrorResume(
                                                        ResponseStatusException.class,
                                                        ex -> {
                                                            assertThat(ex.getStatusCode())
                                                                    .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                                                            return Mono.just(false);
                                                        }))
                                .collectList())
                .assertNext(results -> assertThat(results)
                        .containsExactlyInAnyOrder(true, false))
                .verifyComplete();

        StepVerifier.create(
                        Mono.zip(
                                paymentService.getBalance(USER_ID),
                                paymentService.getBalance(SECOND_USER_ID)
                        ))
                .assertNext(balances -> {
                    assertThat(balances.getT1().add(balances.getT2()))
                            .isEqualByComparingTo("1700");

                    assertThat(java.util.List.of(
                            balances.getT1().longValueExact(),
                            balances.getT2().longValueExact()
                    )).containsExactlyInAnyOrder(700L, 1000L);
                })
                .verifyComplete();
    }

    private void assertBalance(long expected) {
        StepVerifier.create(paymentService.getBalance(USER_ID))
                .assertNext(balance -> assertThat(balance)
                        .isEqualByComparingTo(
                                BigDecimal.valueOf(expected)))
                .verifyComplete();
    }

    private void assertError(
            Mono<?> operation,
            HttpStatus expectedStatus
    ) {
        StepVerifier.create(operation)
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                ex -> assertThat(ex.getStatusCode())
                                        .isEqualTo(expectedStatus)))
                .verify();
    }
}

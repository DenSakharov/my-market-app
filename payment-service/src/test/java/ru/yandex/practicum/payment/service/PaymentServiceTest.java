package ru.yandex.practicum.payment.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentServiceTest {

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(
                BigDecimal.valueOf(1000)
        );
    }

    @Test
    void getBalance_shouldReturnInitialBalance() {
        StepVerifier.create(paymentService.getBalance())
                .expectNext(BigDecimal.valueOf(1000))
                .verifyComplete();
    }

    @Test
    void makePayment_shouldDecreaseBalance() {
        StepVerifier.create(
                        paymentService.makePayment(
                                BigDecimal.valueOf(300)))
                .expectNext(BigDecimal.valueOf(700))
                .verifyComplete();

        StepVerifier.create(paymentService.getBalance())
                .expectNext(BigDecimal.valueOf(700))
                .verifyComplete();
    }

    @Test
    void makePayment_shouldAllowFullBalancePayment() {
        StepVerifier.create(
                        paymentService.makePayment(
                                BigDecimal.valueOf(1000)))
                .expectNext(BigDecimal.ZERO)
                .verifyComplete();
    }

    @Test
    void makePayment_shouldRejectInsufficientFunds() {
        StepVerifier.create(
                        paymentService.makePayment(
                                BigDecimal.valueOf(1500)))
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception -> assertThat(
                                                exception.getStatusCode()
                                        ).isEqualTo(HttpStatus.CONFLICT)
                                ))
                .verify();

        StepVerifier.create(paymentService.getBalance())
                .expectNext(BigDecimal.valueOf(1000))
                .verifyComplete();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -100})
    void makePayment_shouldRejectInvalidAmount(long amount) {
        StepVerifier.create(
                        paymentService.makePayment(
                                BigDecimal.valueOf(amount)))
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception -> assertThat(
                                                exception.getStatusCode()
                                        ).isEqualTo(HttpStatus.BAD_REQUEST)
                                ))
                .verify();

        StepVerifier.create(paymentService.getBalance())
                .expectNext(BigDecimal.valueOf(1000))
                .verifyComplete();
    }

    @Test
    void concurrentPayments_shouldNotOverdrawBalance() {
        var amount = BigDecimal.valueOf(700);

        StepVerifier.create(
                        Flux.range(0, 2)
                                .flatMap(i -> paymentService.makePayment(amount)
                                        .subscribeOn(Schedulers.parallel())
                                        .map(balance -> true)
                                        .onErrorResume(
                                                ResponseStatusException.class,
                                                ex -> {
                                                    assertThat(ex.getStatusCode())
                                                            .isEqualTo(HttpStatus.CONFLICT);
                                                    return Mono.just(false);
                                                }
                                        ))
                                .collectList()
                )
                .assertNext(results -> assertThat(results)
                        .containsExactlyInAnyOrder(true, false))
                .verifyComplete();

        StepVerifier.create(paymentService.getBalance())
                .expectNext(BigDecimal.valueOf(300))
                .verifyComplete();
    }
}
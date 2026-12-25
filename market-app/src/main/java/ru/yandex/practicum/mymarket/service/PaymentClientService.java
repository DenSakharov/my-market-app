package ru.yandex.practicum.mymarket.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.payment.api.PaymentApi;
import ru.yandex.practicum.mymarket.payment.dto.BalanceResponse;
import ru.yandex.practicum.mymarket.payment.dto.PaymentRequest;
import ru.yandex.practicum.mymarket.payment.dto.PaymentResponse;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

@Service
public class PaymentClientService {

    private final PaymentApi paymentApi;

    public PaymentClientService(PaymentApi paymentApi) {
        this.paymentApi = paymentApi;
    }

    public Mono<BigDecimal> getBalance() {
        return paymentApi.getBalance()
                .map(BalanceResponse::getBalance)
                .timeout(Duration.ofSeconds(3));
    }

    public Mono<PaymentResponse> makePayment(BigDecimal amount) {
        return paymentApi.makePayment(
                        new PaymentRequest().amount(amount))
                .timeout(Duration.ofSeconds(3))
                .onErrorMap(
                        WebClientResponseException.Conflict.class,
                        error -> new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Недостаточно средств",
                                error))
                .onErrorMap(
                        error -> error instanceof WebClientRequestException
                                || error instanceof TimeoutException
                                || error instanceof WebClientResponseException,
                        error -> new ResponseStatusException(
                                HttpStatus.SERVICE_UNAVAILABLE,
                                "Не удалось подтвердить оплату",
                                error));
    }
}
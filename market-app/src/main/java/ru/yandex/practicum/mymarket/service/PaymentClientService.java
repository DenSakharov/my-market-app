package ru.yandex.practicum.mymarket.service;

import org.springframework.beans.factory.annotation.Value;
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
import java.util.UUID;
import java.util.concurrent.TimeoutException;

@Service
public class PaymentClientService {

    private final PaymentApi paymentApi;
    private final Duration timeout;

    public PaymentClientService(
            PaymentApi paymentApi,
            @Value("${payment.timeout}") Duration timeout
    ) {
        this.paymentApi = paymentApi;
        this.timeout = timeout;
    }

    public Mono<BigDecimal> getBalance(Long userId) {
        if (userId == null || userId <= 0) {
            return Mono.error(new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Некорректный идентификатор пользователя"
            ));
        }

        return paymentApi.getBalance(userId)
                .map(BalanceResponse::getBalance)
                .timeout(timeout);
    }

    public Mono<PaymentResponse> makePayment(
            Long userId,
            UUID purchaseId,
            BigDecimal amount
    ) {
        if (userId == null
                || userId <= 0
                || purchaseId == null
                || amount == null
                || amount.signum() <= 0) {
            return Mono.error(new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Некорректные параметры оплаты"
            ));
        }

        return paymentApi.makePayment(
                        new PaymentRequest()
                                .userId(userId)
                                .purchaseId(purchaseId)
                                .amount(amount))
                .timeout(timeout)
                .onErrorMap(
                        WebClientResponseException.BadRequest.class,
                        error -> new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Некорректные параметры оплаты",
                                error))
                .onErrorMap(
                        WebClientResponseException.Conflict.class,
                        error -> new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Недостаточно средств",
                                error))
                .onErrorMap(
                        WebClientResponseException.UnprocessableEntity.class,
                        error -> new ResponseStatusException(
                                HttpStatus.UNPROCESSABLE_ENTITY,
                                "Идентификатор покупки использован "
                                        + "с другим пользователем или суммой",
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
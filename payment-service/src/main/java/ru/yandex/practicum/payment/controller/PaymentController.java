package ru.yandex.practicum.payment.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.payment.api.PaymentApi;
import ru.yandex.practicum.payment.dto.BalanceResponse;
import ru.yandex.practicum.payment.dto.PaymentRequest;
import ru.yandex.practicum.payment.dto.PaymentResponse;
import ru.yandex.practicum.payment.service.PaymentService;

@RestController
public class PaymentController implements PaymentApi {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Override
    public Mono<ResponseEntity<BalanceResponse>> getBalance(
            Long userId,
            ServerWebExchange exchange
    ) {
        return paymentService.getBalance(userId)
                .map(balance -> new BalanceResponse()
                        .balance(balance))
                .map(ResponseEntity::ok);
    }

    @Override
    public Mono<ResponseEntity<PaymentResponse>> makePayment(
            Mono<PaymentRequest> paymentRequest,
            ServerWebExchange exchange
    ) {
        return paymentRequest
                .flatMap(request -> paymentService.makePayment(
                        request.getUserId(),
                        request.getPurchaseId(),
                        request.getAmount()
                ))
                .map(balance -> new PaymentResponse()
                        .success(true)
                        .balance(balance))
                .map(ResponseEntity::ok);
    }
}
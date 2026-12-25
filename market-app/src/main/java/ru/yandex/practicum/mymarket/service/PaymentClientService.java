package ru.yandex.practicum.mymarket.service;

import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.payment.api.PaymentApi;
import ru.yandex.practicum.mymarket.payment.dto.BalanceResponse;
import ru.yandex.practicum.mymarket.payment.dto.PaymentRequest;
import ru.yandex.practicum.mymarket.payment.dto.PaymentResponse;

import java.math.BigDecimal;
import java.time.Duration;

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
                .timeout(Duration.ofSeconds(3));
    }
}
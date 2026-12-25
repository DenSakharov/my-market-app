package ru.yandex.practicum.payment.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class PaymentService {

    private final AtomicReference<BigDecimal> balance;

    public PaymentService(
            @Value("${payment.initial-balance}") BigDecimal initialBalance
    ) {
        if (initialBalance.signum() < 0) {
            throw new IllegalArgumentException(
                    "Initial balance cannot be negative"
            );
        }

        this.balance = new AtomicReference<>(initialBalance);
    }

    public Mono<BigDecimal> getBalance() {
        return Mono.fromSupplier(balance::get);
    }

    public Mono<BigDecimal> makePayment(BigDecimal amount) {
        return Mono.fromSupplier(() -> {
            if (amount == null || amount.signum() <= 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Payment amount must be positive"
                );
            }

            return balance.updateAndGet(currentBalance -> {
                if (currentBalance.compareTo(amount) < 0) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Insufficient funds"
                    );
                }

                return currentBalance.subtract(amount);
            });
        });
    }
}
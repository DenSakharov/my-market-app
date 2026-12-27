package ru.yandex.practicum.payment.service;

import org.springframework.http.HttpStatus;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class PaymentService {

    private final DatabaseClient database;
    private final TransactionalOperator transaction;

    public PaymentService(
            DatabaseClient database,
            ReactiveTransactionManager transactionManager
    ) {
        this.database = database;

        var definition = new DefaultTransactionDefinition();

        definition.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );

        definition.setIsolationLevel(
                TransactionDefinition.ISOLATION_READ_COMMITTED
        );

        this.transaction = TransactionalOperator.create(
                transactionManager,
                definition
        );
    }

    public Mono<BigDecimal> getBalance() {
        return readBalance(false);
    }

    public Mono<BigDecimal> makePayment(
            UUID purchaseId,
            BigDecimal amount
    ) {
        if (purchaseId == null
                || amount == null
                || amount.signum() <= 0) {

            return Mono.error(new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Purchase identifier and positive amount are required"
            ));
        }

        Mono<ProcessedPayment> operation = readBalance(true)
                .flatMap(balance -> findPayment(purchaseId)
                        .flatMap(previous -> {
                            if (previous.amount().compareTo(amount) != 0) {
                                return Mono.error(
                                        new ResponseStatusException(
                                                HttpStatus.UNPROCESSABLE_ENTITY,
                                                "Purchase identifier was used with another amount"
                                        )
                                );
                            }

                            return Mono.just(previous);
                        })
                        .switchIfEmpty(Mono.defer(() ->
                                processNew(purchaseId, amount, balance)
                        ))
                );

        return transaction.transactional(operation)
                .flatMap(result -> result.success()
                        ? Mono.just(result.balanceAfter())
                        : Mono.error(new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Insufficient funds"
                )));
    }

    private Mono<BigDecimal> readBalance(boolean lock) {
        return database.sql(
                        "SELECT amount FROM payment.balance WHERE id = 1"
                                + (lock ? " FOR UPDATE" : "")
                )
                .mapValue(BigDecimal.class)
                .one()
                .switchIfEmpty(Mono.error(
                        new IllegalStateException("Payment balance is missing")
                ));
    }

    private Mono<ProcessedPayment> findPayment(UUID purchaseId) {
        return database.sql("""
                        SELECT amount, success, balance_after
                        FROM payment.payments
                        WHERE purchase_id = :purchaseId
                        """)
                .bind("purchaseId", purchaseId)
                .map((row, metadata) -> new ProcessedPayment(
                        row.get("amount", BigDecimal.class),
                        Boolean.TRUE.equals(
                                row.get("success", Boolean.class)
                        ),
                        row.get("balance_after", BigDecimal.class)
                ))
                .one();
    }

    private Mono<ProcessedPayment> processNew(
            UUID purchaseId,
            BigDecimal amount,
            BigDecimal balance
    ) {
        boolean success = balance.compareTo(amount) >= 0;

        BigDecimal balanceAfter = success
                ? balance.subtract(amount)
                : balance;

        ProcessedPayment result = new ProcessedPayment(
                amount,
                success,
                balanceAfter
        );

        Mono<Void> updateBalance = success
                ? database.sql("""
                        UPDATE payment.balance
                        SET amount = :balance
                        WHERE id = 1
                        """)
                .bind("balance", balanceAfter)
                .fetch()
                .rowsUpdated()
                .flatMap(updated -> updated == 1
                        ? Mono.<Void>empty()
                        : Mono.error(new IllegalStateException(
                        "Payment balance update failed"
                )))
                : Mono.empty();

        return updateBalance.then(Mono.defer(() ->
                database.sql("""
                        INSERT INTO payment.payments (
                            purchase_id,
                            amount,
                            success,
                            balance_after
                        )
                        VALUES (
                            :purchaseId,
                            :amount,
                            :success,
                            :balanceAfter
                        )
                        """)
                        .bind("purchaseId", purchaseId)
                        .bind("amount", amount)
                        .bind("success", success)
                        .bind("balanceAfter", balanceAfter)
                        .fetch()
                        .rowsUpdated()
                        .flatMap(inserted -> inserted == 1
                                ? Mono.just(result)
                                : Mono.error(new IllegalStateException(
                                "Payment result insert failed"
                        )))
        ));
    }

    private record ProcessedPayment(
            BigDecimal amount,
            boolean success,
            BigDecimal balanceAfter
    ) {
    }
}
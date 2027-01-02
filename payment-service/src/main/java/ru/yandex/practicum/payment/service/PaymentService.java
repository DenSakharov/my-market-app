package ru.yandex.practicum.payment.service;

import org.springframework.beans.factory.annotation.Value;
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
    private final BigDecimal initialBalance;

    public PaymentService(
            DatabaseClient database,
            ReactiveTransactionManager transactionManager,
            @Value("${payment.initial-balance}") BigDecimal initialBalance
    ) {
        if (initialBalance.signum() < 0) {
            throw new IllegalArgumentException(
                    "Initial balance cannot be negative"
            );
        }

        this.database = database;
        this.initialBalance = initialBalance;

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

    public Mono<BigDecimal> getBalance(Long userId) {
        if (userId == null || userId <= 0) {
            return Mono.error(new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid user identifier is required"
            ));
        }

        return transaction.transactional(
                ensureAccount(userId)
                        .then(Mono.defer(() ->
                                readBalance(userId, false)))
        );
    }

    public Mono<BigDecimal> makePayment(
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
                    "User identifier, purchase identifier "
                            + "and positive amount are required"
            ));
        }

        Mono<ProcessedPayment> operation =
                lockPurchase(purchaseId)
                        .then(Mono.defer(() ->
                                findPayment(purchaseId)))
                        .flatMap(previous -> {
                            if (!previous.userId().equals(userId)
                                    || previous.amount()
                                    .compareTo(amount) != 0) {

                                return Mono.error(
                                        new ResponseStatusException(
                                                HttpStatus.UNPROCESSABLE_ENTITY,
                                                "Purchase identifier was used "
                                                        + "with another user or amount"
                                        )
                                );
                            }

                            return Mono.just(previous);
                        })
                        .switchIfEmpty(Mono.defer(() ->
                                ensureAccount(userId)
                                        .then(Mono.defer(() ->
                                                readBalance(userId, true)))
                                        .flatMap(balance ->
                                                processNew(
                                                        userId,
                                                        purchaseId,
                                                        amount,
                                                        balance
                                                ))
                        ));

        return transaction.transactional(operation)
                .flatMap(result -> result.success()
                        ? Mono.just(result.balanceAfter())
                        : Mono.error(new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Insufficient funds"
                )));
    }

    private Mono<Void> ensureAccount(Long userId) {
        return database.sql("""
                        INSERT INTO payment.balance (
                            user_id,
                            amount
                        )
                        VALUES (
                            :userId,
                            :initialBalance
                        )
                        ON CONFLICT (user_id) DO NOTHING
                        """)
                .bind("userId", userId)
                .bind("initialBalance", initialBalance)
                .fetch()
                .rowsUpdated()
                .then();
    }

    private Mono<Void> lockPurchase(UUID purchaseId) {
        long lockKey = purchaseId.getMostSignificantBits()
                ^ purchaseId.getLeastSignificantBits();

        return database.sql("""
                        SELECT pg_advisory_xact_lock(:lockKey)
                        """)
                .bind("lockKey", lockKey)
                .map((row, metadata) -> Boolean.TRUE)
                .one()
                .then();
    }

    private Mono<BigDecimal> readBalance(
            Long userId,
            boolean lock
    ) {
        return database.sql(
                        """
                        SELECT amount
                        FROM payment.balance
                        WHERE user_id = :userId
                        """
                                + (lock ? " FOR UPDATE" : "")
                )
                .bind("userId", userId)
                .mapValue(BigDecimal.class)
                .one()
                .switchIfEmpty(Mono.error(
                        new IllegalStateException(
                                "Payment balance is missing"
                        )
                ));
    }

    private Mono<ProcessedPayment> findPayment(UUID purchaseId) {
        return database.sql("""
                        SELECT user_id,
                               amount,
                               success,
                               balance_after
                        FROM payment.payments
                        WHERE purchase_id = :purchaseId
                        """)
                .bind("purchaseId", purchaseId)
                .map((row, metadata) -> new ProcessedPayment(
                        row.get("user_id", Long.class),
                        row.get("amount", BigDecimal.class),
                        Boolean.TRUE.equals(
                                row.get("success", Boolean.class)
                        ),
                        row.get("balance_after", BigDecimal.class)
                ))
                .one();
    }

    private Mono<ProcessedPayment> processNew(
            Long userId,
            UUID purchaseId,
            BigDecimal amount,
            BigDecimal balance
    ) {
        boolean success = balance.compareTo(amount) >= 0;

        BigDecimal balanceAfter = success
                ? balance.subtract(amount)
                : balance;

        ProcessedPayment result = new ProcessedPayment(
                userId,
                amount,
                success,
                balanceAfter
        );

        Mono<Void> updateBalance = success
                ? database.sql("""
                        UPDATE payment.balance
                        SET amount = :balance
                        WHERE user_id = :userId
                        """)
                .bind("userId", userId)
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
                            user_id,
                            amount,
                            success,
                            balance_after
                        )
                        VALUES (
                            :purchaseId,
                            :userId,
                            :amount,
                            :success,
                            :balanceAfter
                        )
                        """)
                        .bind("purchaseId", purchaseId)
                        .bind("userId", userId)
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
            Long userId,
            BigDecimal amount,
            boolean success,
            BigDecimal balanceAfter
    ) {
    }
}
package ru.yandex.practicum.mymarket.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.function.Tuple2;
import reactor.util.function.Tuples;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.model.OrderItem;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;

import java.math.BigDecimal;
import java.util.List;

@Service
public class CheckoutService {

    private static final Logger log =
            LoggerFactory.getLogger(CheckoutService.class);

    private final CartItemRepository cartItemRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ItemService itemService;
    private final PaymentClientService paymentClientService;
    private final TransactionalOperator transaction;

    public CheckoutService(
            CartItemRepository cartItemRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            ItemService itemService,
            PaymentClientService paymentClientService,
            ReactiveTransactionManager transactionManager
    ) {
        this.cartItemRepository = cartItemRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.itemService = itemService;
        this.paymentClientService = paymentClientService;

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

    public Mono<Long> buy(Long userId) {
        return transaction.transactional(
                        Mono.defer(() -> preparePurchase(userId)))
                .flatMap(this::pay)
                .flatMap(result ->
                        transaction.transactional(
                                        Mono.defer(() ->
                                                finishPurchase(userId, result)))
                                .onErrorMap(
                                        error -> !(error instanceof
                                                ResponseStatusException),
                                        error -> {
                                            log.error(
                                                    "Failed to complete purchase {}",
                                                    result.orderId(),
                                                    error
                                            );

                                            return new ResponseStatusException(
                                                    HttpStatus.SERVICE_UNAVAILABLE,
                                                    "Не удалось завершить покупку",
                                                    error
                                            );
                                        }))
                .flatMap(result -> result.error() == null
                        ? Mono.just(result.orderId())
                        : Mono.error(result.error()));
    }

    private Mono<Long> lockCart(Long userId) {
        return cartItemRepository.lockCart(userId)
                .switchIfEmpty(Mono.error(
                        new IllegalStateException("Cart lock is missing")
                ));
    }

    private Mono<Order> preparePurchase(Long userId) {
        return lockCart(userId)
                .then(Mono.defer(() ->
                        orderRepository.findFirstByUserIdAndStatus(
                                userId,
                                OrderStatus.REVIEW_REQUIRED)))
                .hasElement()
                .flatMap(reviewRequired -> {
                    if (reviewRequired) {
                        return Mono.error(new ResponseStatusException(
                                HttpStatus.UNPROCESSABLE_ENTITY,
                                "Покупка требует проверки"
                        ));
                    }

                    return orderRepository.findFirstByUserIdAndStatus(
                                    userId,
                                    OrderStatus.PENDING)
                            .switchIfEmpty(
                                    Mono.defer(() ->
                                            createPurchase(userId)));
                });
    }

    private Mono<Order> createPurchase(Long userId) {
        return cartItemRepository.findAllForUpdate(userId)
                .switchIfEmpty(Flux.error(
                        new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Корзина пуста"
                        )))
                .collectList()
                .flatMapMany(Flux::fromIterable)
                .concatMap(cartItem ->
                        itemService.findFreshById(cartItem.getItemId())
                                .map(item -> Tuples.of(
                                        item,
                                        cartItem.getCount()
                                )))
                .collectList()
                .flatMap(positions -> {
                    long totalSum = calculateTotalSum(positions);

                    return orderRepository
                            .save(new Order(userId, totalSum))
                            .flatMap(order -> {
                                var orderItems = positions.stream()
                                        .map(position -> new OrderItem(
                                                order.getId(),
                                                position.getT1(),
                                                position.getT2()
                                        ))
                                        .toList();

                                return orderItemRepository
                                        .saveAll(orderItems)
                                        .then(Mono.just(order));
                            });
                });
    }

    private Mono<CheckoutResult> pay(Order order) {
        return paymentClientService.makePayment(
                        order.getUserId(),
                        order.getPurchaseId(),
                        BigDecimal.valueOf(order.getTotalSum())
                )
                .switchIfEmpty(Mono.error(
                        new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "Пустой ответ платёжного сервиса"
                        )))
                .flatMap(response -> {
                    if (!Boolean.TRUE.equals(response.getSuccess())) {
                        return Mono.error(new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "Не удалось подтвердить оплату"
                        ));
                    }

                    return Mono.just(
                            new CheckoutResult(order.getId(), null)
                    );
                })
                .onErrorResume(
                        ResponseStatusException.class,
                        error -> {
                            if (error.getStatusCode() == HttpStatus.CONFLICT
                                    || error.getStatusCode() == HttpStatus.BAD_REQUEST
                                    || error.getStatusCode() == HttpStatus.UNPROCESSABLE_ENTITY) {

                                return Mono.just(new CheckoutResult(
                                        order.getId(),
                                        error
                                ));
                            }

                            // Результат оплаты неизвестен.
                            // Заказ остаётся PENDING.
                            return Mono.error(error);
                        });
    }

    private Mono<CheckoutResult> finishPurchase(
            Long userId,
            CheckoutResult result
    ) {
        return lockCart(userId)
                .then(Mono.defer(() ->
                        orderRepository.findByIdAndUserId(
                                result.orderId(),
                                userId)))
                .switchIfEmpty(Mono.error(
                        new IllegalStateException("Purchase attempt is missing")
                ))
                .flatMap(order -> {
                    if (order.getStatus() == OrderStatus.COMPLETED) {
                        return Mono.just(
                                new CheckoutResult(order.getId(), null)
                        );
                    }

                    if (order.getStatus() == OrderStatus.REVIEW_REQUIRED) {
                        return Mono.just(new CheckoutResult(
                                order.getId(),
                                new ResponseStatusException(
                                        HttpStatus.UNPROCESSABLE_ENTITY,
                                        "Покупка требует проверки"
                                )
                        ));
                    }

                    if (order.getStatus() == OrderStatus.FAILED) {
                        if (result.error() != null) {
                            return Mono.just(result);
                        }

                        return Mono.error(new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "Несогласованный статус покупки"
                        ));
                    }

                    if (result.error() != null) {
                        if (result.error().getStatusCode()
                                == HttpStatus.UNPROCESSABLE_ENTITY) {

                            order.requireReview();

                            log.error(
                                    "Payment conflict: userId={}, purchaseId={}, orderId={}, amount={}",
                                    userId,
                                    order.getPurchaseId(),
                                    order.getId(),
                                    order.getTotalSum()
                            );
                        } else {
                            order.fail();
                        }

                        return orderRepository.save(order)
                                .thenReturn(result);
                    }

                    order.complete();

                    return orderRepository.save(order)
                            .then(Mono.defer(() ->
                                    cartItemRepository.deleteAllByUserId(userId)))
                            .thenReturn(result);
                });
    }

    private long calculateTotalSum(
            List<Tuple2<Item, Integer>> positions
    ) {
        long total = 0;

        try {
            for (var position : positions) {
                long price = position.getT1().getPrice();
                int count = position.getT2();

                if (price <= 0 || count <= 0) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Некорректная цена или количество товара"
                    );
                }

                long positionTotal = Math.multiplyExact(
                        price,
                        (long) count
                );

                total = Math.addExact(total, positionTotal);
            }

            return total;

        } catch (ArithmeticException error) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Сумма заказа слишком велика",
                    error
            );
        }
    }

    private record CheckoutResult(
            Long orderId,
            ResponseStatusException error
    ) {
    }
}
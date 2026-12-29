package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.*;
import ru.yandex.practicum.mymarket.payment.dto.PaymentResponse;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class CheckoutServiceTest {

    private static final Duration TIMEOUT =
            Duration.ofSeconds(15);

    private static final long ITEM_PRICE = 100L;
    private static final int ITEM_COUNT = 2;

    private static final BigDecimal PAYMENT_AMOUNT =
            BigDecimal.valueOf(ITEM_PRICE * ITEM_COUNT);

    @Autowired
    private CheckoutService checkoutService;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @MockitoBean
    private PaymentClientService paymentClientService;

    @Autowired
    private CartService cartService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private DatabaseClient databaseClient;

    private Long userId;

    @BeforeEach
    void setUp() {
        orderItemRepository.deleteAll()
                .then(orderRepository.deleteAll())
                .then(cartItemRepository.deleteAll())
                .then(itemRepository.deleteAll())
                .block(TIMEOUT);

        userId = databaseClient.sql(
                "INSERT INTO users (username, password_hash, enabled) " +
                "VALUES (:username, 'unused-test-hash', true) RETURNING id")
                .bind("username", "test-" + UUID.randomUUID())
                .map((row, metadata) -> row.get("id", Long.class))
                .one()
                .block(TIMEOUT);

        cartItemRepository.createCartLock(userId).block(TIMEOUT);
    }

    @Test
    void buy_shouldCreateOrderAndClearCart() {
        var item = createCart();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(successfulPayment());

        var orderId = checkoutService.buy(userId).block(TIMEOUT);

        assertThat(orderId).isNotNull();

        var order = orderRepository.findById(orderId)
                .block(TIMEOUT);

        assertThat(order).isNotNull();

        assertThat(order.getStatus())
                .isEqualTo(OrderStatus.COMPLETED);

        assertThat(order.getUserId()).isEqualTo(userId);
        assertThat(order.getPurchaseId()).isNotNull();

        assertThat(order.getTotalSum())
                .isEqualTo(PAYMENT_AMOUNT.longValueExact());

        var positions = orderItemRepository
                .findAllByOrderId(orderId)
                .collectList()
                .block(TIMEOUT);

        assertThat(positions).hasSize(1);

        var position = positions.getFirst();

        assertThat(position.getItemId())
                .isEqualTo(item.getId());

        assertThat(position.getCount())
                .isEqualTo(ITEM_COUNT);

        assertThat(position.getPrice())
                .isEqualTo(ITEM_PRICE);

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isZero();

        verify(paymentClientService).makePayment(
                userId,
                order.getPurchaseId(),
                PAYMENT_AMOUNT
        );
    }

    @Test
    void buy_shouldThrowWhenCartIsEmpty() {
        expectError(
                checkoutService.buy(userId),
                HttpStatus.BAD_REQUEST
        );

        assertThat(orderRepository.count().block(TIMEOUT))
                .isZero();

        verifyNoInteractions(paymentClientService);
    }

    @Test
    void buy_shouldPreserveCartWhenFundsAreInsufficient() {
        createCart();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(Mono.error(
                        new ResponseStatusException(
                                HttpStatus.CONFLICT
                        )
                ));

        expectError(
                checkoutService.buy(userId),
                HttpStatus.CONFLICT
        );

        var order = findOnlyOrder();

        assertThat(order.getStatus())
                .isEqualTo(OrderStatus.FAILED);

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isEqualTo(1L);

        verify(paymentClientService).makePayment(
                userId,
                order.getPurchaseId(),
                PAYMENT_AMOUNT
        );
    }

    @Test
    void buy_shouldPreservePendingOrderWhenPaymentIsUnavailable() {
        createCart();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(Mono.error(
                        new ResponseStatusException(
                                HttpStatus.SERVICE_UNAVAILABLE
                        )
                ));

        expectError(
                checkoutService.buy(userId),
                HttpStatus.SERVICE_UNAVAILABLE
        );

        var order = findOnlyOrder();

        assertThat(order.getStatus())
                .isEqualTo(OrderStatus.PENDING);

        assertThat(order.getUserId()).isEqualTo(userId);
        assertThat(order.getPurchaseId()).isNotNull();

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isEqualTo(1L);
    }

    @Test
    void buy_shouldReusePurchaseIdAfterUnknownPaymentResult() {
        createCart();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(
                        Mono.error(new ResponseStatusException(
                                HttpStatus.SERVICE_UNAVAILABLE
                        )),
                        successfulPayment()
                );

        expectError(
                checkoutService.buy(userId),
                HttpStatus.SERVICE_UNAVAILABLE
        );

        var pendingOrder = findOnlyOrder();

        assertThat(pendingOrder.getStatus())
                .isEqualTo(OrderStatus.PENDING);

        var purchaseId = pendingOrder.getPurchaseId();

        var completedOrderId = checkoutService.buy(userId)
                .block(TIMEOUT);

        assertThat(completedOrderId)
                .isEqualTo(pendingOrder.getId());

        var completedOrder = findOnlyOrder();

        assertThat(completedOrder.getStatus())
                .isEqualTo(OrderStatus.COMPLETED);

        assertThat(completedOrder.getPurchaseId())
                .isEqualTo(purchaseId);

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isZero();

        var purchaseIdCaptor =
                ArgumentCaptor.forClass(UUID.class);

        verify(paymentClientService, times(2))
                .makePayment(
                        eq(userId),
                        purchaseIdCaptor.capture(),
                        eq(PAYMENT_AMOUNT)
                );

        assertThat(purchaseIdCaptor.getAllValues())
                .containsExactly(purchaseId, purchaseId);
    }

    @Test
    void buy_shouldRecoverAfterDatabaseFailureFollowingPayment() {
        createCart();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(successfulPayment());

        databaseClient.sql("""
            ALTER TABLE orders
            ADD CONSTRAINT test_reject_completed
            CHECK (status <> 'COMPLETED')
            NOT VALID
            """)
                .then()
                .block(TIMEOUT);

        UUID purchaseId;
        Long orderId;

        try {
            // Оплата успешна, но сохранение заказа завершается ошибкой.
            expectError(
                    checkoutService.buy(userId),
                    HttpStatus.SERVICE_UNAVAILABLE
            );

            var pendingOrder = findOnlyOrder();

            assertThat(pendingOrder.getStatus())
                    .isEqualTo(OrderStatus.PENDING);

            purchaseId = pendingOrder.getPurchaseId();
            orderId = pendingOrder.getId();

            assertThat(purchaseId).isNotNull();

            assertThat(cartItemRepository.count().block(TIMEOUT))
                    .isEqualTo(1L);

            verify(paymentClientService).makePayment(userId, purchaseId,
                    PAYMENT_AMOUNT
            );
        } finally {
            // Восстанавливаем нормальную работу БД.
            databaseClient.sql("""
                ALTER TABLE orders
                DROP CONSTRAINT IF EXISTS test_reject_completed
                """)
                    .then()
                    .block(TIMEOUT);
        }

        // Повторная попытка после восстановления БД.
        var completedOrderId = checkoutService.buy(userId)
                .block(TIMEOUT);

        assertThat(completedOrderId).isEqualTo(orderId);

        var completedOrder = findOnlyOrder();

        assertThat(completedOrder.getStatus())
                .isEqualTo(OrderStatus.COMPLETED);

        assertThat(completedOrder.getPurchaseId())
                .isEqualTo(purchaseId);

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isZero();

        verify(paymentClientService, times(2))
                .makePayment(userId, purchaseId, PAYMENT_AMOUNT);
    }

    @Test
    void buy_shouldRejectMultiplicationOverflow() {
        createCart(Long.MAX_VALUE, 2);

        expectError(checkoutService.buy(userId), HttpStatus.BAD_REQUEST);

        assertThat(orderRepository.count().block(TIMEOUT))
                .isZero();

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isEqualTo(1L);

        verifyNoInteractions(paymentClientService);
    }

    @Test
    void buy_shouldRejectAdditionOverflow() {
        createCart(Long.MAX_VALUE, 1);
        createCart(1L, 1);

        expectError(checkoutService.buy(userId), HttpStatus.BAD_REQUEST);

        assertThat(orderRepository.count().block(TIMEOUT))
                .isZero();

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isEqualTo(2L);

        verifyNoInteractions(paymentClientService);
    }

    @Test
    void buy_shouldRequireReviewAndBlockRetryAfterPaymentConflict() {
        createCart();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(
                        Mono.error(new ResponseStatusException(
                                HttpStatus.SERVICE_UNAVAILABLE
                        )),
                        Mono.error(new ResponseStatusException(
                                HttpStatus.UNPROCESSABLE_ENTITY
                        ))
                );

        // Первая попытка: платёжный сервис недоступен.
        expectError(
                checkoutService.buy(userId),
                HttpStatus.SERVICE_UNAVAILABLE
        );

        var pendingOrder = findOnlyOrder();

        assertThat(pendingOrder.getStatus())
                .isEqualTo(OrderStatus.PENDING);

        var purchaseId = pendingOrder.getPurchaseId();

        // Вторая попытка: конфликт суммы платежа.
        expectError(
                checkoutService.buy(userId),
                HttpStatus.UNPROCESSABLE_ENTITY
        );

        var reviewOrder = findOnlyOrder();

        assertThat(reviewOrder.getStatus())
                .isEqualTo(OrderStatus.REVIEW_REQUIRED);

        assertThat(reviewOrder.getId())
                .isEqualTo(pendingOrder.getId());

        assertThat(reviewOrder.getPurchaseId())
                .isEqualTo(purchaseId);

        // Последующие попытки заблокированы.
        expectError(
                checkoutService.buy(userId),
                HttpStatus.UNPROCESSABLE_ENTITY
        );

        expectError(
                checkoutService.buy(userId),
                HttpStatus.UNPROCESSABLE_ENTITY
        );

        assertThat(findOnlyOrder().getStatus())
                .isEqualTo(OrderStatus.REVIEW_REQUIRED);

        assertThat(cartItemRepository.count().block(TIMEOUT))
                .isEqualTo(1L);

        assertThat(orderRepository.count().block(TIMEOUT))
                .isEqualTo(1L);

        verify(paymentClientService, times(2))
                .makePayment(userId, purchaseId, PAYMENT_AMOUNT);

        verifyNoMoreInteractions(paymentClientService);
    }

    @Test
    void carts_shouldBeIndependentForDifferentUsers() {
        Long secondUserId = createSecondUser();
        var item = createCart();

        cartService.updateCart(
                secondUserId, item.getId(), CartAction.PLUS
        ).block(TIMEOUT);

        assertThat(cartService.getCart(userId)
                .block(TIMEOUT).total())
                .isEqualTo(200L);

        assertThat(cartService.getCart(secondUserId)
                .block(TIMEOUT).total())
                .isEqualTo(100L);

        cartService.updateCart(
                userId, item.getId(), CartAction.DELETE
        ).block(TIMEOUT);

        assertThat(cartService.getCart(userId)
                .block(TIMEOUT).items())
                .isEmpty();

        assertThat(cartService.getCart(secondUserId)
                .block(TIMEOUT).total())
                .isEqualTo(100L);
    }

    @Test
    void buy_shouldClearOnlyOwnersCartAndHideOrderFromOtherUser() {
        Long secondUserId = createSecondUser();
        var item = createCart();

        cartItemRepository.save(
                new CartItem(secondUserId, item.getId())
        ).block(TIMEOUT);

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(successfulPayment());

        Long orderId = checkoutService.buy(userId)
                .block(TIMEOUT);

        assertThat(orderId).isNotNull();

        StepVerifier.create(
                        cartItemRepository.findAllByUserId(userId))
                .verifyComplete();

        StepVerifier.create(
                        cartItemRepository.findByUserIdAndItemId(
                                secondUserId, item.getId()))
                .assertNext(cartItem ->
                        assertThat(cartItem.getCount()).isEqualTo(1))
                .verifyComplete();

        StepVerifier.create(orderService.findById(userId, orderId))
                .assertNext(order ->
                        assertThat(order.id()).isEqualTo(orderId))
                .verifyComplete();

        StepVerifier.create(orderService.findAll(secondUserId))
                .verifyComplete();

        StepVerifier.create(orderService.findAll(userId))
                .assertNext(order ->
                        assertThat(order.id()).isEqualTo(orderId))
                .verifyComplete();

        StepVerifier.create(
                        orderService.findById(secondUserId, orderId))
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                ex -> assertThat(ex.getStatusCode())
                                        .isEqualTo(HttpStatus.NOT_FOUND)))
                .verify(TIMEOUT);
    }

    @Test
    void pendingOrder_shouldNotBlockAnotherUsersCartOrPurchase() {
        verifyOrderLockIsolation(
                HttpStatus.SERVICE_UNAVAILABLE,
                OrderStatus.PENDING
        );
    }

    @Test
    void reviewRequiredOrder_shouldNotBlockAnotherUsersCartOrPurchase() {
        verifyOrderLockIsolation(
                HttpStatus.UNPROCESSABLE_ENTITY,
                OrderStatus.REVIEW_REQUIRED
        );
    }

    private void verifyOrderLockIsolation(
            HttpStatus paymentError,
            OrderStatus expectedStatus) {

        Long secondUserId = createSecondUser();
        var item = createCart();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(Mono.error(
                        new ResponseStatusException(paymentError)));

        expectError(checkoutService.buy(userId), paymentError);

        var firstOrder = orderRepository
                .findFirstByUserIdAndStatus(userId, expectedStatus)
                .block(TIMEOUT);

        assertThat(firstOrder).isNotNull();

        StepVerifier.create(cartService.updateCart(
                        secondUserId, item.getId(), CartAction.PLUS))
                .verifyComplete();

        when(paymentClientService.makePayment(
                eq(secondUserId),
                any(UUID.class),
                eq(BigDecimal.valueOf(ITEM_PRICE))))
                .thenReturn(successfulPayment());

        Long secondOrderId = checkoutService.buy(secondUserId)
                .block(TIMEOUT);

        assertThat(secondOrderId)
                .isNotNull()
                .isNotEqualTo(firstOrder.getId());

        var secondOrder = orderRepository
                .findById(secondOrderId)
                .block(TIMEOUT);

        assertThat(secondOrder.getUserId())
                .isEqualTo(secondUserId);

        assertThat(secondOrder.getStatus())
                .isEqualTo(OrderStatus.COMPLETED);

        assertThat(secondOrder.getPurchaseId())
                .isNotEqualTo(firstOrder.getPurchaseId());

        assertThat(orderRepository.findById(firstOrder.getId())
                .block(TIMEOUT).getStatus())
                .isEqualTo(expectedStatus);

        assertThat(cartService.getCart(userId)
                .block(TIMEOUT).total())
                .isEqualTo(PAYMENT_AMOUNT.longValueExact());

        assertThat(cartService.getCart(secondUserId)
                .block(TIMEOUT).items())
                .isEmpty();
    }

    private Long createSecondUser() {
        Long secondUserId = databaseClient.sql("""
                    INSERT INTO users
                        (username, password_hash, enabled)
                    VALUES
                        (:username, 'unused-test-hash', true)
                    RETURNING id
                    """)
                .bind("username", "test-" + UUID.randomUUID())
                .map((row, metadata) -> row.get("id", Long.class))
                .one()
                .block(TIMEOUT);

        assertThat(secondUserId).isNotNull();

        cartItemRepository.createCartLock(secondUserId)
                .block(TIMEOUT);

        return secondUserId;
    }

    private Item createCart() {
        return createCart(ITEM_PRICE, ITEM_COUNT);
    }

    private Item createCart(long price, int count) {
        var item = itemRepository.save(
                new Item(
                        "Тестовый товар",
                        "Описание",
                        null,
                        null,
                        price
                )
        ).block(TIMEOUT);

        assertThat(item).isNotNull();

        var cartItem = new CartItem(userId, item.getId());

        for (int i = 1; i < count; i++) {
            cartItem.increment();
        }

        cartItemRepository.save(cartItem).block(TIMEOUT);

        return item;
    }

    private Order findOnlyOrder() {
        var order = orderRepository.findAll()
                .single()
                .block(TIMEOUT);

        assertThat(order).isNotNull();

        return order;
    }

    private Mono<PaymentResponse> successfulPayment() {
        return Mono.just(
                new PaymentResponse()
                        .success(true)
                        .balance(BigDecimal.valueOf(10000))
        );
    }

    private void expectError(
            Mono<Long> result,
            HttpStatus expectedStatus
    ) {
        StepVerifier.create(result)
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception -> assertThat(
                                                exception.getStatusCode()
                                        ).isEqualTo(expectedStatus)
                                ))
                .verify(TIMEOUT);
    }
}
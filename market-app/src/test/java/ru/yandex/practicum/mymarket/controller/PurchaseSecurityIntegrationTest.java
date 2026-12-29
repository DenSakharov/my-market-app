package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.*;
import ru.yandex.practicum.mymarket.payment.dto.PaymentResponse;
import ru.yandex.practicum.mymarket.repository.*;
import ru.yandex.practicum.mymarket.service.PaymentClientService;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.reactive.server
        .SecurityMockServerConfigurers.*;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PurchaseSecurityIntegrationTest {

    private static final Duration TIMEOUT =
            Duration.ofSeconds(15);

    private static final BigDecimal PAYMENT_AMOUNT =
            BigDecimal.valueOf(200);

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private UserRepository userRepository;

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

    private WebTestClient client;

    private User alice;
    private User bob;
    private Item item;

    @BeforeEach
    void setUp() {
        client = WebTestClient
                .bindToApplicationContext(applicationContext)
                .apply(springSecurity())
                .configureClient()
                .responseTimeout(TIMEOUT)
                .build();

        alice = createUser();
        bob = createUser();

        item = itemRepository.save(
                new Item(
                        "Тестовый товар",
                        "Описание",
                        null,
                        null,
                        100L
                )
        ).block(TIMEOUT);

        var aliceCart = new CartItem(
                alice.getId(), item.getId());

        aliceCart.increment();

        cartItemRepository.save(aliceCart)
                .block(TIMEOUT);

        cartItemRepository.save(
                new CartItem(bob.getId(), item.getId())
        ).block(TIMEOUT);

        when(paymentClientService.getBalance(anyLong()))
                .thenReturn(Mono.just(
                        BigDecimal.valueOf(10000)));
    }

    @ParameterizedTest
    @EnumSource(CartAction.class)
    void pendingPurchase_shouldRejectDirectCartModification(
            CartAction action) {

        verifyLockedCart(
                action,
                HttpStatus.SERVICE_UNAVAILABLE,
                OrderStatus.PENDING,
                "unavailable"
        );
    }

    @ParameterizedTest
    @EnumSource(CartAction.class)
    void reviewRequired_shouldRejectDirectCartModification(
            CartAction action) {

        verifyLockedCart(
                action,
                HttpStatus.UNPROCESSABLE_ENTITY,
                OrderStatus.REVIEW_REQUIRED,
                "reviewRequired"
        );
    }

    @Test
    void reviewRequired_shouldRejectDirectPurchaseRetry() {
        Order order = createLockedPurchase(
                HttpStatus.UNPROCESSABLE_ENTITY,
                OrderStatus.REVIEW_REQUIRED,
                "reviewRequired"
        );

        for (int i = 0; i < 3; i++) {
            authenticated(alice)
                    .post()
                    .uri("/buy")
                    .exchange()
                    .expectStatus().is3xxRedirection()
                    .expectHeader().valueMatches(
                            "Location",
                            ".*/cart/items\\?paymentError=reviewRequired$");
        }

        assertOrderUnchanged(order);
        assertCartCount(alice, 2);
        assertCartCount(bob, 1);

        verify(paymentClientService, times(1))
                .makePayment(
                        alice.getId(),
                        order.getPurchaseId(),
                        PAYMENT_AMOUNT
                );

        verifyNoMoreInteractions(paymentClientService);
    }

    @Test
    void emptyCart_shouldRejectDirectPurchase() {
        cartItemRepository.deleteAllByUserId(alice.getId())
                .block(TIMEOUT);

        authenticated(alice)
                .post()
                .uri("/buy")
                .exchange()
                .expectStatus().isBadRequest();

        assertNoOrders(alice);
        assertCartCount(alice, 0);
        assertCartCount(bob, 1);

        verifyNoInteractions(paymentClientService);
    }

    @Test
    void insufficientFunds_shouldPreserveCartAndFailOrder() {
        when(paymentClientService.makePayment(
                eq(alice.getId()),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(Mono.error(
                        new ResponseStatusException(
                                HttpStatus.CONFLICT)));

        authenticated(alice)
                .post()
                .uri("/buy")
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location",
                        ".*/cart/items\\?paymentError=insufficient$");

        Order order = findOnlyOrder(alice);

        assertThat(order.getStatus())
                .isEqualTo(OrderStatus.FAILED);

        assertThat(order.getTotalSum()).isEqualTo(200L);

        assertCartCount(alice, 2);
        assertCartCount(bob, 1);
        assertNoOrders(bob);

        verify(paymentClientService).makePayment(
                alice.getId(),
                order.getPurchaseId(),
                PAYMENT_AMOUNT
        );
    }

    @Test
    void cartModification_shouldIgnoreForgedUserId() {
        authenticated(alice)
                .post()
                .uri("/cart/items?userId=" + bob.getId())
                .body(BodyInserters
                        .fromFormData(
                                "id", item.getId().toString())
                        .with("action", "PLUS")
                        .with("userId", bob.getId().toString()))
                .exchange()
                .expectStatus().isOk();

        assertCartCount(alice, 3);
        assertCartCount(bob, 1);

        verify(paymentClientService)
                .getBalance(alice.getId());

        verify(paymentClientService, never())
                .getBalance(bob.getId());
    }

    @Test
    void purchase_shouldIgnoreForgedUserId() {
        when(paymentClientService.makePayment(
                eq(alice.getId()),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(successfulPayment());

        authenticated(alice)
                .post()
                .uri("/buy?userId=" + bob.getId())
                .body(BodyInserters.fromFormData(
                        "userId", bob.getId().toString()))
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location",
                        ".*/orders/\\d+\\?newOrder=true$");

        Order order = findOnlyOrder(alice);

        assertThat(order.getUserId())
                .isEqualTo(alice.getId());

        assertThat(order.getStatus())
                .isEqualTo(OrderStatus.COMPLETED);

        assertCartCount(alice, 0);
        assertCartCount(bob, 1);
        assertNoOrders(bob);

        verify(paymentClientService).makePayment(
                alice.getId(),
                order.getPurchaseId(),
                PAYMENT_AMOUNT
        );

        verifyNoMoreInteractions(paymentClientService);
    }

    @Test
    void foreignOrder_shouldNotBeAccessibleThroughHttp() {
        when(paymentClientService.makePayment(
                eq(alice.getId()),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(successfulPayment());

        authenticated(alice)
                .post()
                .uri("/buy")
                .exchange()
                .expectStatus().is3xxRedirection();

        Order order = findOnlyOrder(alice);

        authenticated(alice)
                .get()
                .uri("/orders/" + order.getId())
                .exchange()
                .expectStatus().isOk();

        authenticated(bob)
                .get()
                .uri("/orders/" + order.getId())
                .exchange()
                .expectStatus().isNotFound();

        authenticated(bob)
                .get()
                .uri("/orders/" + order.getId()
                        + "?userId=" + alice.getId())
                .exchange()
                .expectStatus().isNotFound();

        assertCartCount(bob, 1);
        assertNoOrders(bob);

        assertThat(findOnlyOrder(alice).getStatus())
                .isEqualTo(OrderStatus.COMPLETED);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, Long.MAX_VALUE})
    void unknownItem_shouldNotBeAddedToCart(long itemId) {
        authenticated(alice)
                .post()
                .uri("/cart/items")
                .body(BodyInserters
                        .fromFormData("id", Long.toString(itemId))
                        .with("action", "PLUS"))
                .exchange()
                .expectStatus().isNotFound();

        assertCartCount(alice, 2);
        assertCartCount(bob, 1);
        assertNoOrders(alice);

        assertThat(cartItemRepository
                .findAllByUserId(alice.getId())
                .collectList()
                .block(TIMEOUT))
                .hasSize(1);

        verifyNoInteractions(paymentClientService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "", "plus", "123"})
    void invalidCartAction_shouldNotModifyData(String action) {
        authenticated(alice)
                .post()
                .uri("/cart/items")
                .body(BodyInserters
                        .fromFormData(
                                "id", item.getId().toString())
                        .with("action", action))
                .exchange()
                .expectStatus().isBadRequest();

        assertCartCount(alice, 2);
        assertCartCount(bob, 1);
        assertNoOrders(alice);

        verifyNoInteractions(paymentClientService);
    }

    @Test
    void missingItemId_shouldNotModifyData() {
        authenticated(alice)
                .post()
                .uri("/cart/items")
                .body(BodyInserters
                        .fromFormData("action", "PLUS"))
                .exchange()
                .expectStatus().isBadRequest();

        assertCartCount(alice, 2);
        assertCartCount(bob, 1);

        verifyNoInteractions(paymentClientService);
    }

    @Test
    void missingAction_shouldNotModifyData() {
        authenticated(alice)
                .post()
                .uri("/cart/items")
                .body(BodyInserters.fromFormData(
                        "id", item.getId().toString()))
                .exchange()
                .expectStatus().isBadRequest();

        assertCartCount(alice, 2);
        assertCartCount(bob, 1);

        verifyNoInteractions(paymentClientService);
    }

    private void verifyLockedCart(
            CartAction action,
            HttpStatus paymentError,
            OrderStatus expectedStatus,
            String redirectError) {

        Order order = createLockedPurchase(
                paymentError,
                expectedStatus,
                redirectError
        );

        authenticated(alice)
                .post()
                .uri("/cart/items")
                .body(BodyInserters
                        .fromFormData(
                                "id", item.getId().toString())
                        .with("action", action.name()))
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.CONFLICT);

        assertCartCount(alice, 2);
        assertCartCount(bob, 1);
        assertOrderUnchanged(order);

        verify(paymentClientService).makePayment(
                alice.getId(),
                order.getPurchaseId(),
                PAYMENT_AMOUNT
        );

        verifyNoMoreInteractions(paymentClientService);
    }

    private Order createLockedPurchase(
            HttpStatus paymentError,
            OrderStatus expectedStatus,
            String redirectError) {

        when(paymentClientService.makePayment(
                eq(alice.getId()),
                any(UUID.class),
                eq(PAYMENT_AMOUNT)))
                .thenReturn(Mono.error(
                        new ResponseStatusException(paymentError)));

        authenticated(alice)
                .post()
                .uri("/buy")
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location",
                        ".*/cart/items\\?paymentError="
                                + redirectError + "$");

        Order order = findOnlyOrder(alice);

        assertThat(order.getStatus())
                .isEqualTo(expectedStatus);

        assertThat(order.getTotalSum())
                .isEqualTo(200L);

        return order;
    }

    private void assertOrderUnchanged(Order original) {
        Order actual = findOnlyOrder(alice);

        assertThat(actual.getId())
                .isEqualTo(original.getId());

        assertThat(actual.getPurchaseId())
                .isEqualTo(original.getPurchaseId());

        assertThat(actual.getStatus())
                .isEqualTo(original.getStatus());

        assertThat(actual.getTotalSum())
                .isEqualTo(original.getTotalSum());

        var positions = orderItemRepository
                .findAllByOrderId(actual.getId())
                .collectList()
                .block(TIMEOUT);

        assertThat(positions).hasSize(1);

        assertThat(positions.getFirst().getItemId())
                .isEqualTo(item.getId());

        assertThat(positions.getFirst().getCount())
                .isEqualTo(2);

        assertThat(positions.getFirst().getPrice())
                .isEqualTo(100L);
    }

    private void assertCartCount(User user, int expected) {
        var cartItem = cartItemRepository
                .findByUserIdAndItemId(
                        user.getId(), item.getId())
                .block(TIMEOUT);

        if (expected == 0) {
            assertThat(cartItem).isNull();
        } else {
            assertThat(cartItem).isNotNull();
            assertThat(cartItem.getCount())
                    .isEqualTo(expected);
        }
    }

    private Order findOnlyOrder(User user) {
        return orderRepository.findAll()
                .filter(order ->
                        user.getId().equals(order.getUserId()))
                .single()
                .block(TIMEOUT);
    }

    private void assertNoOrders(User user) {
        assertThat(orderRepository.findAll()
                .filter(order ->
                        user.getId().equals(order.getUserId()))
                .collectList()
                .block(TIMEOUT))
                .isEmpty();
    }

    private User createUser() {
        User user = userRepository.save(
                new User(
                        "purchase-test-" + UUID.randomUUID(),
                        "unused-test-hash",
                        true
                )
        ).block(TIMEOUT);

        assertThat(user).isNotNull();

        cartItemRepository.createCartLock(user.getId())
                .block(TIMEOUT);

        return user;
    }

    private WebTestClient authenticated(User user) {
        return client
                .mutateWith(mockUser(user.getUsername())
                        .roles("USER"))
                .mutateWith(csrf());
    }

    private Mono<PaymentResponse> successfulPayment() {
        return Mono.just(
                new PaymentResponse()
                        .success(true)
                        .balance(BigDecimal.valueOf(9800))
        );
    }
}
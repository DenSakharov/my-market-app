package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.payment.dto.PaymentResponse;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class OrderPurchaseConcurrencyTest {

    private static final Duration TIMEOUT =
            Duration.ofSeconds(15);

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private DatabaseClient databaseClient;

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

    @Test
    void simultaneousPurchases_shouldCreateExactlyOneOrder() {
        // Arrange
        String username = "test-" + UUID.randomUUID();

        Long userId = databaseClient.sql(
                "INSERT INTO users (username, password_hash, enabled) " +
                "VALUES (:username, 'unused-test-hash', true) RETURNING id")
                .bind("username", username)
                .map((row, metadata) -> row.get("id", Long.class))
                .one()
                .block(TIMEOUT);

        cartItemRepository.createCartLock(userId).block(TIMEOUT);

        var paymentCalls = new AtomicInteger();
        var secondPaymentArrived = Sinks.<Boolean>one();

        when(paymentClientService.makePayment(
                eq(userId),
                any(UUID.class),
                any(BigDecimal.class)))
                .thenAnswer(invocation -> Mono.defer(() -> {
                    int callNumber = paymentCalls.incrementAndGet();

                    if (callNumber == 2) {
                        secondPaymentArrived.tryEmitValue(true);
                    }

                    return secondPaymentArrived.asMono()
                            .timeout(Duration.ofSeconds(10))
                            .map(ignored -> new PaymentResponse()
                                    .success(true)
                                    .balance(BigDecimal.valueOf(10000)));
                }));

        Item item = itemRepository.save(
                new Item("Тестовый товар", "Описание",
                        null, null, 100L)
        ).block(TIMEOUT);

        CartItem cartItem = new CartItem(userId, item.getId());
        cartItem.increment();

        cartItemRepository.save(cartItem).block(TIMEOUT);

        long ordersBefore = orderRepository.count()
                .block(TIMEOUT);

        WebTestClient client = WebTestClient
                .bindToApplicationContext(applicationContext)
                .apply(springSecurity())
                .configureClient()
                .responseTimeout(TIMEOUT)
                .build()
                .mutateWith(mockUser(username).roles("USER"))
                .mutateWith(csrf());

        // Act
        var statuses = Mono.zip(
                buy(client),
                buy(client)
        ).block(TIMEOUT);

        // Assert
        assertThat(List.of(
                statuses.getT1(),
                statuses.getT2()
        )).contains(303)
                .allMatch(status -> status == 303 || status == 400);

        assertThat(orderRepository.count().block(TIMEOUT))
                .isEqualTo(ordersBefore + 1);

        assertThat(cartItemRepository.findAllByUserId(userId).count().block(TIMEOUT))
                .isZero();

        var orderItems = orderItemRepository.findAll()
                .filter(position ->
                        item.getId().equals(position.getItemId()))
                .collectList()
                .block(TIMEOUT);

        assertThat(orderItems).hasSize(1);
        assertThat(orderItems.getFirst().getCount())
                .isEqualTo(2);
        var purchaseIdCaptor =
                ArgumentCaptor.forClass(UUID.class);

        var amountCaptor = ArgumentCaptor.forClass(BigDecimal.class);

        verify(paymentClientService, times(2))
                .makePayment(
                        eq(userId),
                        purchaseIdCaptor.capture(),
                        amountCaptor.capture()
                );

        assertThat(amountCaptor.getAllValues())
                .containsOnly(BigDecimal.valueOf(200));

        assertThat(paymentCalls.get()).isEqualTo(2);

        assertThat(purchaseIdCaptor.getAllValues())
                .hasSize(2)
                .doesNotContainNull()
                .containsOnly(purchaseIdCaptor.getValue());

        var order = orderRepository
                .findAllByUserIdAndStatus(userId, OrderStatus.COMPLETED)
                .filter(o -> purchaseIdCaptor.getValue()
                        .equals(o.getPurchaseId()))
                .single()
                .block(TIMEOUT);

        assertThat(order).isNotNull();
        assertThat(order.getTotalSum()).isEqualTo(200L);
    }

    private Mono<Integer> buy(WebTestClient client) {
        return Mono.fromCallable(() ->
                        client.post()
                                .uri("/buy")
                                .exchange()
                                .returnResult(Void.class)
                                .getStatus()
                                .value()
                )
                .subscribeOn(Schedulers.boundedElastic());
    }
}

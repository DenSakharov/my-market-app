package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.reactive.function.client.WebClient;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class OrderPurchaseConcurrencyTest {

    private static final Duration TIMEOUT =
            Duration.ofSeconds(15);

    @LocalServerPort
    private int port;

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
        when(paymentClientService.makePayment(
                any(UUID.class),
                any(BigDecimal.class)))
                .thenReturn(Mono.just(
                        new PaymentResponse()
                                .success(true)
                                .balance(BigDecimal.valueOf(10000))
                ));

        Item item = itemRepository.save(
                new Item("Тестовый товар", "Описание",
                        null, null, 100L)
        ).block(TIMEOUT);

        CartItem cartItem = new CartItem(item.getId());
        cartItem.increment();

        cartItemRepository.save(cartItem).block(TIMEOUT);

        long ordersBefore = orderRepository.count()
                .block(TIMEOUT);

        WebClient client = WebClient.create(
                "http://localhost:" + port
        );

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

        assertThat(cartItemRepository.count().block(TIMEOUT))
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

        verify(paymentClientService, atLeastOnce())
                .makePayment(
                        purchaseIdCaptor.capture(),
                        amountCaptor.capture()
                );

        assertThat(amountCaptor.getAllValues())
                .containsOnly(BigDecimal.valueOf(200));

        assertThat(purchaseIdCaptor.getAllValues())
                .doesNotContainNull()
                .containsOnly(purchaseIdCaptor.getValue());

        var order = orderRepository
                .findAllByStatus(OrderStatus.COMPLETED)
                .filter(o -> purchaseIdCaptor.getValue()
                        .equals(o.getPurchaseId()))
                .single()
                .block(TIMEOUT);

        assertThat(order).isNotNull();
        assertThat(order.getTotalSum()).isEqualTo(200L);
    }

    private Mono<Integer> buy(WebClient client) {
        return client.post()
                .uri("/buy")
                .exchangeToMono(response ->
                        response.releaseBody()
                                .thenReturn(
                                        response.statusCode().value()
                                )
                );
    }
}
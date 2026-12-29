package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import reactor.core.publisher.Flux;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class CartConcurrencyIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final int REQUEST_COUNT = 20;

    @Autowired
    private DatabaseClient databaseClient;

    private Long userId;

    private void createTestUser() {
        userId = databaseClient.sql(
                "INSERT INTO users (username, password_hash, enabled) " +
                "VALUES (:username, 'unused-test-hash', true) RETURNING id")
                .bind("username", "test-" + java.util.UUID.randomUUID())
                .map((row, metadata) -> row.get("id", Long.class))
                .one()
                .block();

        cartItemRepository.createCartLock(userId).block();
    }

    @Autowired
    private CartService cartService;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @BeforeEach
    void setUp() {
        createTestUser();
        orderItemRepository.deleteAll()
                .then(orderRepository.deleteAll())
                .then(cartItemRepository.deleteAll())
                .then(itemRepository.deleteAll())
                .block(TIMEOUT);
    }

    @Test
    void updateCart_shouldNotLoseConcurrentIncrements() {
        Long itemId = createItem();

        updateConcurrently(itemId, CartAction.PLUS, REQUEST_COUNT);

        var cartItems = cartItemRepository.findAllByUserId(userId)
                .collectList()
                .block(TIMEOUT);

        assertThat(cartItems).hasSize(1);

        var cartItem = cartItems.getFirst();

        assertThat(cartItem.getItemId()).isEqualTo(itemId);
        assertThat(cartItem.getCount()).isEqualTo(REQUEST_COUNT);
    }

    @Test
    void updateCart_shouldNotLoseConcurrentDecrements() {
        Long itemId = createItem();

        updateConcurrently(itemId, CartAction.PLUS, REQUEST_COUNT);
        updateConcurrently(itemId, CartAction.MINUS, REQUEST_COUNT - 1);

        var cartItem = cartItemRepository.findByUserIdAndItemId(userId, itemId)
                .block(TIMEOUT);

        assertThat(cartItem).isNotNull();
        assertThat(cartItem.getCount()).isEqualTo(1);
    }

    @Test
    void updateCart_shouldRemoveItemAfterConcurrentDecrements() {
        Long itemId = createItem();

        updateConcurrently(itemId, CartAction.PLUS, REQUEST_COUNT);
        updateConcurrently(itemId, CartAction.MINUS, REQUEST_COUNT + 5);

        assertThat(cartItemRepository.findAllByUserId(userId).count().block(TIMEOUT))
                .isZero();
    }

    private Long createItem() {
        var item = itemRepository.save(
                new Item("Тестовый товар", "Описание", null, null, 100L)
        ).block(TIMEOUT);

        assertThat(item).isNotNull();

        return item.getId();
    }

    private void updateConcurrently(
            Long itemId,
            CartAction action,
            int requestCount
    ) {
        Flux.range(0, requestCount)
                .flatMap(
                        ignored -> cartService.updateCart(userId, itemId, action),
                        requestCount
                )
                .then()
                .block(TIMEOUT);
    }
}
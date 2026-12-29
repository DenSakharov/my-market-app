package ru.yandex.practicum.mymarket.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.boot.test.autoconfigure.data.r2dbc.DataR2dbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;
import ru.yandex.practicum.mymarket.testdata.TestDatabaseHelper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataR2dbcTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class CartItemRepositoryTest {

    private final TestDataFactory testData =
            new TestDataFactory();

    @Autowired
    private DatabaseClient databaseClient;

    private Long userId;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private ItemRepository itemRepository;

    @BeforeEach
    void setUp() {
        userId = TestDatabaseHelper.createUserWithCartLock(
                databaseClient, cartItemRepository);
        cartItemRepository.deleteAll()
                .then(itemRepository.deleteAll())
                .block();
    }

    @Test
    void findByItemId_shouldReturnCartItemWhenExists() {
        // Arrange
        Item item = itemRepository.save(
                testData.createItem()
        ).block();

        CartItem cartItem = new CartItem(userId, item.getId());
        cartItem.increment();

        cartItemRepository.save(cartItem).block();

        // Act & Assert
        StepVerifier.create(
                        cartItemRepository.findByUserIdAndItemId(userId, item.getId()))
                .assertNext(result -> {
                    assertThat(result.getItemId())
                            .isEqualTo(item.getId());

                    assertThat(result.getCount())
                            .isEqualTo(2);
                })
                .verifyComplete();
    }

    @Test
    void findByItemId_shouldReturnEmptyWhenNotInCart() {
        Item item = itemRepository.save(
                testData.createItem()
        ).block();

        StepVerifier.create(
                        cartItemRepository.findByUserIdAndItemId(userId, item.getId()))
                .verifyComplete();
    }

    @Test
    void save_shouldRejectDuplicateItem() {
        Item item = itemRepository.save(
                testData.createItem()
        ).block();

        CartItem cartItem = new CartItem(userId, item.getId());
        CartItem duplicateCartItem = new CartItem(userId, item.getId());

        StepVerifier.create(
                        cartItemRepository.saveAll(
                                List.of(cartItem, duplicateCartItem)))
                .expectNextCount(1)
                .expectError(DataIntegrityViolationException.class)
                .verify();
    }

    @Test
    void save_shouldRejectNullItem() {
        CartItem cartItem = new CartItem(userId, null);

        StepVerifier.create(cartItemRepository.save(cartItem))
                .expectError(DataIntegrityViolationException.class)
                .verify();
    }

    @Test
    void save_shouldRejectNonexistentItem() {
        CartItem cartItem = new CartItem(userId, Long.MAX_VALUE);

        StepVerifier.create(cartItemRepository.save(cartItem))
                .expectError(DataIntegrityViolationException.class)
                .verify();
    }
}
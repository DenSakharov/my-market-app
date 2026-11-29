package ru.yandex.practicum.mymarket.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.test.context.ActiveProfiles;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.testdata.ItemTestDataFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class CartItemRepositoryTest {

    private final ItemTestDataFactory testData =
            new ItemTestDataFactory();

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private ItemRepository itemRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void findByItemId_shouldReturnCartItemWhenExists() {
        // Arrange
        Item item = itemRepository.saveAndFlush(
                testData.createItem()
        );

        CartItem cartItem = new CartItem(item);
        cartItem.increment();

        cartItemRepository.saveAndFlush(cartItem);
        entityManager.clear();

        // Act
        CartItem result = cartItemRepository
                .findByItem_Id(item.getId())
                .orElseThrow();

        // Assert
        assertThat(result.getItem().getId())
                .isEqualTo(item.getId());

        assertThat(result.getCount()).isEqualTo(2);
    }

    @Test
    void findByItemId_shouldReturnEmptyWhenNotInCart() {
        // Arrange
        Item item = itemRepository.saveAndFlush(
                testData.createItem()
        );

        // Act & Assert
        assertThat(cartItemRepository.findByItem_Id(item.getId()))
                .isEmpty();
    }

    @Test
    void save_shouldRejectDuplicateItem() {
        // Arrange
        Item item = itemRepository.saveAndFlush(
                testData.createItem()
        );

        CartItem cartItem = new CartItem(item);

        CartItem duplicateCartItem = new CartItem(item);

        // Act & Assert
        assertThatThrownBy(() ->
                cartItemRepository.saveAllAndFlush(List.of(cartItem, duplicateCartItem)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void save_shouldRejectNullItem() {
        // Arrange
        CartItem cartItem = new CartItem(null);

        // Act & Assert
        assertThatThrownBy(() ->
                cartItemRepository.saveAndFlush(cartItem))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void save_shouldRejectTransientItem() {
        // Arrange
        CartItem cartItem = new CartItem(testData.createItem());

        // Act & Assert
        assertThatThrownBy(() ->
                cartItemRepository.saveAndFlush(cartItem))
                .isInstanceOf(InvalidDataAccessApiUsageException.class);
    }
}
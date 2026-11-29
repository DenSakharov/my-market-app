package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.testdata.ItemTestDataFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class CartServiceIntegrationTest {

    @Autowired
    private CartService cartService;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private ItemRepository itemRepository;

    private final ItemTestDataFactory testData =
            new ItemTestDataFactory();

    private Long itemId;

    @AfterEach
    void tearDown() {
        if (itemId != null) {
            cartItemRepository.findByItem_Id(itemId)
                    .ifPresent(cartItemRepository::delete);

            itemRepository.deleteById(itemId);
        }
    }

    @Test
    void updateCart_shouldPersistNewCartItem() {
        // Arrange
        Long itemId = createItem();

        // Act
        cartService.updateCart(itemId, CartAction.PLUS);

        // Assert
        CartItem cartItem = cartItemRepository
                .findByItem_Id(itemId)
                .orElseThrow();

        assertThat(cartItem.getId()).isNotNull();
        assertThat(cartItem.getCount()).isEqualTo(1);
        assertThat(cartItem.getItem().getId()).isEqualTo(itemId);
    }

    @Test
    void updateCart_shouldPersistIncrement() {
        // Arrange
        Long itemId = createItem();

        var expectedCartItemId = cartItemRepository
                .saveAndFlush(new CartItem(itemRepository.getReferenceById(itemId)))
                .getId();

        // Act
        cartService.updateCart(itemId, CartAction.PLUS);

        // Assert
        CartItem cartItem = cartItemRepository
                .findByItem_Id(itemId)
                .orElseThrow();

        assertThat(cartItem.getId()).isNotNull().isEqualTo(expectedCartItemId);
        assertThat(cartItem.getCount()).isEqualTo(2);
        assertThat(cartItem.getItem().getId()).isEqualTo(itemId);
    }

    @Test
    void updateCart_shouldPersistDecrement() {
        // Arrange
        Long itemId = createItem();
        var expectedCartItem = new CartItem(itemRepository.getReferenceById(itemId));
        expectedCartItem.increment();
        expectedCartItem.increment();

        var expectedCartItemId = cartItemRepository.saveAndFlush(expectedCartItem).getId();

        // Act
        cartService.updateCart(itemId, CartAction.MINUS);

        // Assert
        CartItem cartItem = cartItemRepository
                .findByItem_Id(itemId)
                .orElseThrow();

        assertThat(cartItem.getId()).isEqualTo(expectedCartItemId);
        assertThat(cartItem.getCount()).isEqualTo(2);
        assertThat(cartItem.getItem().getId()).isEqualTo(itemId);
    }

    @Test
    void updateCart_shouldRemoveLastItem() {
        // Arrange
        Long itemId = createItem();
        var expectedCartItem = new CartItem(itemRepository.getReferenceById(itemId));
        cartItemRepository.saveAndFlush(expectedCartItem);

        // Act
        cartService.updateCart(itemId, CartAction.MINUS);

        // Assert
        assertThat(cartItemRepository.findByItem_Id(itemId))
                .isEmpty();
        assertThat(itemRepository.existsById(itemId))
                .isTrue();
    }

    @Test
    void updateCart_shouldDeleteItemRegardlessOfCount() {
        // Arrange
        itemId = createItem();
        var expectedCartItem = new CartItem(itemRepository.getReferenceById(itemId));
        expectedCartItem.increment();
        expectedCartItem.increment();

        cartItemRepository.saveAndFlush(expectedCartItem);

        // Act
        cartService.updateCart(itemId, CartAction.DELETE);

        // Assert
        assertThat(cartItemRepository.findByItem_Id(itemId))
                .isEmpty();
        assertThat(itemRepository.existsById(itemId))
                .isTrue();
    }

    @Test
    void updateCart_shouldDoNothingWhenMinusAndItemNotInCart() {
        // Arrange
        itemId = createItem();

        // Act
        cartService.updateCart(itemId, CartAction.MINUS);

        // Assert
        assertThat(cartItemRepository.findByItem_Id(itemId))
                .isEmpty();

        assertThat(itemRepository.existsById(itemId))
                .isTrue();
    }

    @Test
    void updateCart_shouldDoNothingWhenDeleteAndItemNotInCart() {
        // Arrange
        itemId = createItem();

        // Act
        cartService.updateCart(itemId, CartAction.DELETE);

        // Assert
        assertThat(cartItemRepository.findByItem_Id(itemId))
                .isEmpty();

        assertThat(itemRepository.existsById(itemId))
                .isTrue();
    }

    @Test
    void updateCart_shouldThrowWhenItemDoesNotExist() {
        // Arrange
        itemId = Long.MAX_VALUE;

        // Act & Assert
        assertThatThrownBy(() ->
                cartService.updateCart(itemId, CartAction.PLUS))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.NOT_FOUND)
                );

        assertThat(cartItemRepository.findByItem_Id(itemId))
                .isEmpty();
    }

    private Long createItem() {
        return itemRepository
                .saveAndFlush(testData.createItem())
                .getId();
    }
}
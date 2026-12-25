package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import static org.assertj.core.api.Assertions.assertThat;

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

    private final TestDataFactory testData =
            new TestDataFactory();

    private Long itemId;

    @AfterEach
    void tearDown() {
        if (itemId != null) {
            cartItemRepository.findByItemId(itemId)
                    .flatMap(cartItemRepository::delete)
                    .then(itemRepository.deleteById(itemId))
                    .block();
        }
    }

    @Test
    void updateCart_shouldPersistNewCartItem() {
        // Arrange
        itemId = createItem();

        // Act
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.PLUS))
                .verifyComplete();

        // Assert
        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .assertNext(cartItem -> {
                    assertThat(cartItem.getId()).isNotNull();
                    assertThat(cartItem.getCount()).isEqualTo(1);
                    assertThat(cartItem.getItemId()).isEqualTo(itemId);
                })
                .verifyComplete();
    }

    @Test
    void updateCart_shouldPersistIncrement() {
        // Arrange
        itemId = createItem();

        var expectedCartItemId = cartItemRepository
                .save(new CartItem(itemId))
                .block()
                .getId();

        // Act
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.PLUS))
                .verifyComplete();

        // Assert
        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .assertNext(cartItem -> {
                    assertThat(cartItem.getId())
                            .isNotNull()
                            .isEqualTo(expectedCartItemId);

                    assertThat(cartItem.getCount()).isEqualTo(2);
                    assertThat(cartItem.getItemId()).isEqualTo(itemId);
                })
                .verifyComplete();
    }

    @Test
    void updateCart_shouldPersistDecrement() {
        // Arrange
        itemId = createItem();

        var expectedCartItem = new CartItem(itemId);
        expectedCartItem.increment();
        expectedCartItem.increment();

        var expectedCartItemId = cartItemRepository
                .save(expectedCartItem)
                .block()
                .getId();

        // Act
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.MINUS))
                .verifyComplete();

        // Assert
        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .assertNext(cartItem -> {
                    assertThat(cartItem.getId())
                            .isEqualTo(expectedCartItemId);

                    assertThat(cartItem.getCount()).isEqualTo(2);
                    assertThat(cartItem.getItemId()).isEqualTo(itemId);
                })
                .verifyComplete();
    }

    @Test
    void updateCart_shouldRemoveLastItem() {
        // Arrange
        itemId = createItem();

        cartItemRepository.save(new CartItem(itemId))
                .block();

        // Act
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.MINUS))
                .verifyComplete();

        // Assert
        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .verifyComplete();

        StepVerifier.create(
                        itemRepository.existsById(itemId))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void updateCart_shouldDeleteItemRegardlessOfCount() {
        // Arrange
        itemId = createItem();

        var expectedCartItem = new CartItem(itemId);
        expectedCartItem.increment();
        expectedCartItem.increment();

        cartItemRepository.save(expectedCartItem).block();

        // Act
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.DELETE))
                .verifyComplete();

        // Assert
        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .verifyComplete();

        StepVerifier.create(
                        itemRepository.existsById(itemId))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void updateCart_shouldDoNothingWhenMinusAndItemNotInCart() {
        // Arrange
        itemId = createItem();

        // Act
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.MINUS))
                .verifyComplete();

        // Assert
        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .verifyComplete();

        StepVerifier.create(
                        itemRepository.existsById(itemId))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void updateCart_shouldDoNothingWhenDeleteAndItemNotInCart() {
        // Arrange
        itemId = createItem();

        // Act
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.DELETE))
                .verifyComplete();

        // Assert
        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .verifyComplete();

        StepVerifier.create(
                        itemRepository.existsById(itemId))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void updateCart_shouldThrowWhenItemDoesNotExist() {
        // Arrange
        Long itemId = Long.MAX_VALUE;

        // Act & Assert
        StepVerifier.create(
                        cartService.updateCart(itemId, CartAction.PLUS))
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception ->
                                                assertThat(exception.getStatusCode())
                                                        .isEqualTo(HttpStatus.NOT_FOUND)
                                ))
                .verify();

        StepVerifier.create(
                        cartItemRepository.findByItemId(itemId))
                .verifyComplete();
    }

    private Long createItem() {
        return itemRepository
                .save(testData.createItem())
                .block()
                .getId();
    }
}
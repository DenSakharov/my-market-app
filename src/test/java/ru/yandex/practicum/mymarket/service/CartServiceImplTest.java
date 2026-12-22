package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
class CartServiceImplTest {

    private static final Long ITEM_ID = 1L;

    private final TestDataFactory testData =
            new TestDataFactory();

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ItemService itemService;

    @InjectMocks
    private CartServiceImpl cartService;

    @Test
    void updateCart_shouldAddItemWhenNotInCart() {
        // Arrange
        Item item = testData.createItem(ITEM_ID);

        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.empty());

        when(itemService.findById(ITEM_ID))
                .thenReturn(Mono.just(item));

        when(cartItemRepository.save(any(CartItem.class)))
                .thenAnswer(invocation ->
                        Mono.just(invocation.<CartItem>getArgument(0)));

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.PLUS))
                .verifyComplete();

        // Assert
        ArgumentCaptor<CartItem> captor =
                ArgumentCaptor.forClass(CartItem.class);

        verify(cartItemRepository).save(captor.capture());

        CartItem savedItem = captor.getValue();

        assertThat(savedItem.getItemId()).isEqualTo(ITEM_ID);
        assertThat(savedItem.getCount()).isEqualTo(1);
    }

    @Test
    void updateCart_shouldIncrementExistingItem() {
        // Arrange
        CartItem cartItem = new CartItem(ITEM_ID);

        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.just(cartItem));

        when(cartItemRepository.save(cartItem))
                .thenReturn(Mono.just(cartItem));

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.PLUS))
                .verifyComplete();

        // Assert
        assertThat(cartItem.getCount()).isEqualTo(2);

        verify(cartItemRepository).save(cartItem);
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDecrementExistingItem() {
        // Arrange
        CartItem cartItem = new CartItem(ITEM_ID);
        cartItem.increment();

        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.just(cartItem));

        when(cartItemRepository.save(cartItem))
                .thenReturn(Mono.just(cartItem));

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.MINUS))
                .verifyComplete();

        // Assert
        assertThat(cartItem.getCount()).isEqualTo(1);

        verify(cartItemRepository, never()).delete(any(CartItem.class));
        verify(cartItemRepository).save(cartItem);
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDeleteItemWhenCountIsOneAndActionIsMinus() {
        // Arrange
        CartItem cartItem = new CartItem(ITEM_ID);

        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.just(cartItem));

        when(cartItemRepository.delete(cartItem))
                .thenReturn(Mono.empty());

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.MINUS))
                .verifyComplete();

        // Assert
        verify(cartItemRepository).delete(cartItem);
        verify(cartItemRepository, never()).save(any(CartItem.class));
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDoNothingWhenMinusAndItemNotInCart() {
        // Arrange
        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.empty());

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.MINUS))
                .verifyComplete();

        // Assert
        verify(cartItemRepository, never()).delete(any(CartItem.class));
        verify(cartItemRepository, never()).save(any(CartItem.class));
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDeleteExistingItem() {
        // Arrange
        CartItem expectedCartItem = new CartItem(ITEM_ID);
        expectedCartItem.increment();
        expectedCartItem.increment();

        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.just(expectedCartItem));

        when(cartItemRepository.delete(expectedCartItem))
                .thenReturn(Mono.empty());

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.DELETE))
                .verifyComplete();

        // Assert
        verify(cartItemRepository).delete(expectedCartItem);
        verify(cartItemRepository, never()).save(any(CartItem.class));
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDoNothingWhenDeleteAndItemNotInCart() {
        // Arrange
        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.empty());

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.DELETE))
                .verifyComplete();

        // Assert
        verify(cartItemRepository, never()).delete(any(CartItem.class));
        verify(cartItemRepository, never()).save(any(CartItem.class));
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldThrowWhenItemDoesNotExist() {
        // Arrange
        when(cartItemRepository.findByItemId(ITEM_ID))
                .thenReturn(Mono.empty());

        when(itemService.findById(ITEM_ID))
                .thenReturn(Mono.error(
                        new ResponseStatusException(NOT_FOUND)
                ));

        // Act & Assert
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.PLUS))
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception ->
                                                assertThat(exception.getStatusCode())
                                                        .isEqualTo(NOT_FOUND)
                                ))
                .verify();

        verify(cartItemRepository, never()).delete(any(CartItem.class));
        verify(cartItemRepository, never()).save(any(CartItem.class));
    }
}
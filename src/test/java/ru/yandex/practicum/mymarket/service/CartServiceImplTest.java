package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.testdata.ItemTestDataFactory;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
class CartServiceImplTest {

    private static final Long ITEM_ID = 1L;

    private final ItemTestDataFactory testData =
            new ItemTestDataFactory();

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ItemService itemService;

    @InjectMocks
    private CartServiceImpl cartService;

    @Test
    void updateCart_shouldAddItemWhenNotInCart() {
        // Arrange
        Item item = testData.createItem();

        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.empty());

        when(itemService.findById(ITEM_ID))
                .thenReturn(item);

        // Act
        cartService.updateCart(ITEM_ID, CartAction.PLUS);

        // Assert
        ArgumentCaptor<CartItem> captor =
                ArgumentCaptor.forClass(CartItem.class);

        verify(cartItemRepository).save(captor.capture());

        CartItem savedItem = captor.getValue();

        assertThat(savedItem.getItem()).isSameAs(item);
        assertThat(savedItem.getCount()).isEqualTo(1);
    }

    @Test
    void updateCart_shouldIncrementExistingItem() {
        // Arrange
        CartItem cartItem = new CartItem(
                testData.createItem()
        );

        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.of(cartItem));

        // Act
        cartService.updateCart(ITEM_ID, CartAction.PLUS);

        // Assert
        assertThat(cartItem.getCount()).isEqualTo(2);

        verify(cartItemRepository, never()).save(any());
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDecrementExistingItem() {
        // Arrange
        CartItem cartItem = new CartItem(testData.createItem());
        cartItem.increment();

        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.of(cartItem));

        // Act
        cartService.updateCart(ITEM_ID, CartAction.MINUS);

        // Assert
        assertThat(cartItem.getCount()).isEqualTo(1);

        verify(cartItemRepository, never()).delete(any());
        verify(cartItemRepository, never()).save(any());
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDeleteItemWhenCountIsOneAndActionIsMinus() {
        // Arrange
        CartItem cartItem = new CartItem(testData.createItem());

        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.of(cartItem));

        // Act
        cartService.updateCart(ITEM_ID, CartAction.MINUS);

        // Assert
        verify(cartItemRepository).delete(cartItem);
        verify(cartItemRepository, never()).save(any());
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDoNothingWhenMinusAndItemNotInCart() {
        // Arrange
        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.empty());

        // Act
        cartService.updateCart(ITEM_ID, CartAction.MINUS);

        // Assert
        verify(cartItemRepository, never()).delete(any());
        verify(cartItemRepository, never()).save(any());
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDeleteExistingItem() {
        // Arrange
        CartItem expectedCartItem = new CartItem(testData.createItem());
        expectedCartItem.increment();
        expectedCartItem.increment();

        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.of(expectedCartItem));

        // Act
        cartService.updateCart(ITEM_ID, CartAction.DELETE);

        // Assert
        verify(cartItemRepository).delete(expectedCartItem);
        verify(cartItemRepository, never()).save(any());
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldDoNothingWhenDeleteAndItemNotInCart() {
        // Arrange
        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.empty());

        // Act
        cartService.updateCart(ITEM_ID, CartAction.DELETE);

        // Assert
        verify(cartItemRepository, never()).delete(any());
        verify(cartItemRepository, never()).save(any());
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldThrowWhenItemDoesNotExist() {
        // Arrange
        when(cartItemRepository.findByItem_Id(ITEM_ID))
                .thenReturn(Optional.empty());

        when(itemService.findById(ITEM_ID))
                .thenThrow(new ResponseStatusException(NOT_FOUND));

        // Act & Assert
        assertThatThrownBy(() ->
                cartService.updateCart(ITEM_ID, CartAction.PLUS))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(NOT_FOUND)
                );
        verify(cartItemRepository, never()).delete(any());
        verify(cartItemRepository, never()).save(any());
    }
}
package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.*;

@ExtendWith(MockitoExtension.class)
class CartServiceImplTest {

    private static final Long ITEM_ID = 1L;

    private final TestDataFactory testData =
            new TestDataFactory();

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ItemService itemService;

    @Mock
    private OrderRepository orderRepository;

    @InjectMocks
    private CartServiceImpl cartService;

    @BeforeEach
    void setUp() {
        lenient().when(cartItemRepository.lockCart())
                .thenReturn(Mono.just(1));

        lenient().when(orderRepository.findFirstByStatus(OrderStatus.PENDING))
                .thenReturn(Mono.empty());

        lenient().when(orderRepository.findFirstByStatus(OrderStatus.REVIEW_REQUIRED))
                .thenReturn(Mono.empty());
    }

    @Test
    void updateCart_shouldAddItemWhenNotInCart() {
        // Arrange
        Item item = testData.createItem(ITEM_ID);

        when(cartItemRepository.findAll())
                .thenReturn(Flux.empty());

        when(cartItemRepository.incrementItem(ITEM_ID))
                .thenReturn(Mono.just(0));

        when(itemService.findFreshById(ITEM_ID))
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

        verify(cartItemRepository).incrementItem(ITEM_ID);
        verify(cartItemRepository).save(captor.capture());

        CartItem savedItem = captor.getValue();

        assertThat(savedItem.getItemId()).isEqualTo(ITEM_ID);
        assertThat(savedItem.getCount()).isEqualTo(1);
    }

    @Test
    void updateCart_shouldIncrementExistingItem() {
        // Arrange
        CartItem cartItem = new CartItem(ITEM_ID);
        Item item = createItemWithPrice(ITEM_ID, 100L);

        when(cartItemRepository.findAll())
                .thenReturn(Flux.just(cartItem));

        when(itemService.findById(ITEM_ID))
                .thenReturn(Mono.just(item));

        when(itemService.findFreshById(ITEM_ID))
                .thenReturn(Mono.just(item));

        when(cartItemRepository.incrementItem(ITEM_ID))
                .thenReturn(Mono.just(1));

        // Act
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.PLUS))
                .verifyComplete();

        // Assert
        verify(cartItemRepository).incrementItem(ITEM_ID);
        verify(cartItemRepository, never()).save(any(CartItem.class));
    }

    @Test
    void updateCart_shouldDecrementExistingItem() {
        // Arrange
        CartItem cartItem = new CartItem(ITEM_ID);
        cartItem.increment();

        when(cartItemRepository.findByItemIdForUpdate(ITEM_ID))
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

        when(cartItemRepository.findByItemIdForUpdate(ITEM_ID))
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
        when(cartItemRepository.findByItemIdForUpdate(ITEM_ID))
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
        when(itemService.findFreshById(ITEM_ID))
                .thenReturn(Mono.error(
                        new ResponseStatusException(NOT_FOUND)
                ));

        when(cartItemRepository.findAll())
                .thenReturn(Flux.empty());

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

    @Test
    void updateCart_shouldRejectChangesWhenPurchaseIsPending() {
        // Arrange
        when(orderRepository.findFirstByStatus(OrderStatus.PENDING))
                .thenReturn(Mono.just(new Order(100L)));

        // Act & Assert
        for (CartAction action : CartAction.values()) {
            StepVerifier.create(cartService.updateCart(ITEM_ID, action))
                    .expectErrorSatisfies(error ->
                            assertThat(error)
                                    .isInstanceOfSatisfying(
                                            ResponseStatusException.class,
                                            exception ->
                                                    assertThat(exception.getStatusCode())
                                                            .isEqualTo(CONFLICT)
                                    ))
                    .verify();
        }

        verify(cartItemRepository, times(CartAction.values().length))
                .lockCart();

        verifyNoMoreInteractions(cartItemRepository);
        verifyNoInteractions(itemService);
    }

    @Test
    void updateCart_shouldThrowWhenCartLockIsMissing() {
        // Arrange
        when(cartItemRepository.lockCart())
                .thenReturn(Mono.empty());

        // Act & Assert
        StepVerifier.create(
                        cartService.updateCart(ITEM_ID, CartAction.PLUS))
                .expectErrorMatches(error ->
                        error instanceof IllegalStateException
                                && "Cart lock is missing".equals(error.getMessage()))
                .verify();

        verify(cartItemRepository).lockCart();
        verifyNoMoreInteractions(cartItemRepository);
        verifyNoInteractions(itemService);
    }

    @Test
    void getCart_shouldCalculateTotalSum() {
        // Arrange
        CartItem cartItem = new CartItem(ITEM_ID);
        cartItem.increment();

        Item item = createItemWithPrice(ITEM_ID, 100L);

        when(cartItemRepository.findAll())
                .thenReturn(Flux.just(cartItem));

        when(itemService.findById(ITEM_ID))
                .thenReturn(Mono.just(item));

        // Act & Assert
        StepVerifier.create(cartService.getCart())
                .assertNext(cart ->
                        assertThat(cart.total()).isEqualTo(200L))
                .verifyComplete();
    }

    @Test
    void getCart_shouldRejectMultiplicationOverflow() {
        // Arrange
        CartItem cartItem = new CartItem(ITEM_ID);
        cartItem.increment();

        Item item = createItemWithPrice(ITEM_ID, Long.MAX_VALUE);

        when(cartItemRepository.findAll())
                .thenReturn(Flux.just(cartItem));

        when(itemService.findById(ITEM_ID))
                .thenReturn(Mono.just(item));

        // Act & Assert
        StepVerifier.create(cartService.getCart())
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                exception -> {
                                    assertThat(exception.getStatusCode())
                                            .isEqualTo(BAD_REQUEST);

                                    assertThat(exception.getCause())
                                            .isInstanceOf(ArithmeticException.class);
                                }))
                .verify();
    }

    @Test
    void getCart_shouldRejectAdditionOverflow() {
        // Arrange
        long secondItemId = 2L;

        CartItem firstCartItem = new CartItem(ITEM_ID);
        CartItem secondCartItem = new CartItem(secondItemId);

        Item firstItem = createItemWithPrice(ITEM_ID, Long.MAX_VALUE);
        Item secondItem = createItemWithPrice(secondItemId, 1L);

        when(cartItemRepository.findAll())
                .thenReturn(Flux.just(firstCartItem, secondCartItem));

        when(itemService.findById(ITEM_ID))
                .thenReturn(Mono.just(firstItem));

        when(itemService.findById(secondItemId))
                .thenReturn(Mono.just(secondItem));

        // Act & Assert
        StepVerifier.create(cartService.getCart())
                .expectErrorSatisfies(error ->
                        assertThat(error).isInstanceOfSatisfying(
                                ResponseStatusException.class,
                                exception -> {
                                    assertThat(exception.getStatusCode())
                                            .isEqualTo(BAD_REQUEST);

                                    assertThat(exception.getCause())
                                            .isInstanceOf(ArithmeticException.class);
                                }))
                .verify();
    }

    @Test
    void updateCart_shouldRejectChangesWhenPurchaseRequiresReview() {
        when(orderRepository.findFirstByStatus(OrderStatus.REVIEW_REQUIRED))
                .thenReturn(Mono.just(new Order(100L)));

        for (CartAction action : CartAction.values()) {
            StepVerifier.create(cartService.updateCart(ITEM_ID, action))
                    .expectErrorSatisfies(error ->
                            assertThat(error).isInstanceOfSatisfying(
                                    ResponseStatusException.class,
                                    exception -> assertThat(exception.getStatusCode())
                                            .isEqualTo(CONFLICT)
                            ))
                    .verify();
        }

        verify(cartItemRepository, times(CartAction.values().length))
                .lockCart();

        verifyNoMoreInteractions(cartItemRepository);
        verifyNoInteractions(itemService);
    }

    private Item createItemWithPrice(Long id, long price) {
        Item item = spy(testData.createItem(id));
        doReturn(price).when(item).getPrice();
        return item;
    }
}
package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.dto.OrderDto;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.AssertionsForClassTypes.tuple;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
public class OrderServiceImplTest {

    private static final Long ORDER_ID = 1L;

    private final TestDataFactory testData =
            new TestDataFactory();

    @Mock OrderRepository orderRepository;

    @Mock CartItemRepository cartItemRepository;

    @InjectMocks OrderServiceImpl orderService;

    @Test
    void buy_shouldCreateOrderAndClearCart() {
        // Arrange
        var item1 = testData.createItem();
        var item2 = testData.createItem();

        var cartItem1 = mock(CartItem.class);
        var cartItem2 = mock(CartItem.class);

        when(cartItem1.getItem()).thenReturn(item1);
        when(cartItem1.getCount()).thenReturn(2);

        when(cartItem2.getItem()).thenReturn(item2);
        when(cartItem2.getCount()).thenReturn(3);

        var cartItems = List.of(cartItem1, cartItem2);

        when(cartItemRepository.findAll()).thenReturn(cartItems);

        long expectedTotalSum =
                item1.getPrice() * 2L + item2.getPrice() * 3L;

        var savedOrder = mock(Order.class);

        when(savedOrder.getId()).thenReturn(ORDER_ID);

        when(orderRepository.save(any(Order.class)))
                .thenReturn(savedOrder);

        // Act
        Long actualOrderId = orderService.buy();

        // Assert
        ArgumentCaptor<Order> captor =
                ArgumentCaptor.forClass(Order.class);

        verify(orderRepository).save(captor.capture());

        Order order = captor.getValue();

        assertThat(actualOrderId).isEqualTo(ORDER_ID);
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getTotalSum()).isEqualTo(expectedTotalSum);

        verify(cartItemRepository).deleteAll(cartItems);
    }

    @Test
    void buy_shouldThrowWhenCartIsEmpty() {
        // Arrange
        when(cartItemRepository.findAll())
                .thenReturn(List.of());

        // Act & Assert
        assertThatThrownBy(() -> orderService.buy())
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(BAD_REQUEST)
                );

        verifyNoInteractions(orderRepository);
        verify(cartItemRepository, never()).deleteAll(any());
    }

    @Test
    void findAll_shouldReturnOrders() {
        // Arrange
        var item1 = testData.createItem(1L);
        var item2 = testData.createItem(2L);

        var order1 = testData.createOrder(1L, item1, 2);
        var order2 = testData.createOrder(2L, item2, 3);

        when(orderRepository.findAll())
                .thenReturn(List.of(order1, order2));

        // Act
        var result = orderService.findAll();

        // Assert
        assertThat(result)
                .extracting(OrderDto::id, OrderDto::totalSum)
                .containsExactly(
                        tuple(1L, item1.getPrice() * 2L),
                        tuple(2L, item2.getPrice() * 3L)
                );
    }

    @Test
    void findAll_shouldReturnEmptyListWhenNoOrders() {
        // Arrange
        when(orderRepository.findAll())
                .thenReturn(List.of());

        // Act
        var result = orderService.findAll();

        // Assert
        assertThat(result).isEmpty();
    }

    @Test
    void findById_shouldReturnOrder() {
        // Arrange
        var expectedItem = testData.createItem(1L);
        var expectedOrder = testData.createOrder(ORDER_ID, expectedItem, 3);

        when(orderRepository.findById(ORDER_ID))
                .thenReturn(Optional.of(expectedOrder));

        // Act
        var orderDto = orderService.findById(ORDER_ID);

        // Assert
        assertThat(orderDto.id()).isEqualTo(ORDER_ID);
        assertThat(orderDto.totalSum())
                .isEqualTo(expectedItem.getPrice() * 3L);
        assertThat(orderDto.items()).hasSize(1);

        var actualItem = orderDto.items().getFirst();

        assertThat(actualItem.count()).isEqualTo(3);
        assertThat(actualItem.id()).isEqualTo(expectedItem.getId());
        assertThat(actualItem.price()).isEqualTo(expectedItem.getPrice());
        assertThat(actualItem.description()).isEqualTo(expectedItem.getDescription());
        assertThat(actualItem.title()).isEqualTo(expectedItem.getTitle());
        assertThat(actualItem.imgPath()).isEqualTo("/items/" + expectedItem.getId() + "/image");
    }

    @Test
    void findById_shouldThrowWhenOrderNotFound() {
        // Arrange
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());

        // Act & Assert
        assertThatThrownBy(() -> orderService.findById(ORDER_ID))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(NOT_FOUND));
    }
}

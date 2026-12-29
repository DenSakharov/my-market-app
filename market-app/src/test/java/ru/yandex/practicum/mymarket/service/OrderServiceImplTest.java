package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.dto.OrderDto;
import ru.yandex.practicum.mymarket.model.OrderItem;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    private static final Long USER_ID = TestDataFactory.USER_ID;
    private static final Long ORDER_ID = 1L;

    private final TestDataFactory testData =
            new TestDataFactory();

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private ItemService itemService;

    @Mock
    private CheckoutService checkoutService;

    @InjectMocks
    private OrderServiceImpl orderService;

    @Test
    void buy_shouldDelegateToCheckoutService() {
        when(checkoutService.buy(USER_ID))
                .thenReturn(Mono.just(ORDER_ID));

        StepVerifier.create(orderService.buy(USER_ID))
                .expectNext(ORDER_ID)
                .verifyComplete();

        verify(checkoutService).buy(USER_ID);

        verifyNoInteractions(
                orderRepository,
                orderItemRepository,
                itemService
        );
    }

    @Test
    void findAll_shouldReturnCompletedOrders() {
        // Arrange
        var item1 = testData.createItem(1L);
        var item2 = testData.createItem(2L);

        var order1 = testData.createOrder(1L, item1, 2);
        var order2 = testData.createOrder(2L, item2, 3);

        var orderItem1 = new OrderItem(1L, item1, 2);
        var orderItem2 = new OrderItem(2L, item2, 3);

        when(orderRepository.findAllByUserIdAndStatus(USER_ID, OrderStatus.COMPLETED))
                .thenReturn(Flux.just(order1, order2));

        when(orderItemRepository.findAllByOrderId(1L))
                .thenReturn(Flux.just(orderItem1));

        when(orderItemRepository.findAllByOrderId(2L))
                .thenReturn(Flux.just(orderItem2));

        when(itemService.findById(item1.getId()))
                .thenReturn(Mono.just(item1));

        when(itemService.findById(item2.getId()))
                .thenReturn(Mono.just(item2));

        // Act & Assert
        StepVerifier.create(orderService.findAll(USER_ID).collectList())
                .assertNext(result ->
                        assertThat(result)
                                .extracting(
                                        OrderDto::id,
                                        OrderDto::totalSum
                                )
                                .containsExactlyInAnyOrder(
                                        tuple(1L, item1.getPrice() * 2L),
                                        tuple(2L, item2.getPrice() * 3L)
                                ))
                .verifyComplete();
    }

    @Test
    void findAll_shouldReturnEmptyListWhenNoOrders() {
        when(orderRepository.findAllByUserIdAndStatus(USER_ID, OrderStatus.COMPLETED))
                .thenReturn(Flux.empty());

        StepVerifier.create(orderService.findAll(USER_ID))
                .verifyComplete();
    }

    @Test
    void findById_shouldReturnCompletedOrder() {
        // Arrange
        var expectedItem = testData.createItem(1L);

        var expectedOrder =
                testData.createOrder(ORDER_ID, expectedItem, 3);

        var orderItem =
                new OrderItem(ORDER_ID, expectedItem, 3);

        when(orderRepository.findByIdAndUserIdAndStatus(
                ORDER_ID,
                USER_ID,
                OrderStatus.COMPLETED))
                .thenReturn(Mono.just(expectedOrder));

        when(orderItemRepository.findAllByOrderId(ORDER_ID))
                .thenReturn(Flux.just(orderItem));

        when(itemService.findById(expectedItem.getId()))
                .thenReturn(Mono.just(expectedItem));

        // Act & Assert
        StepVerifier.create(orderService.findById(USER_ID, ORDER_ID))
                .assertNext(orderDto -> {
                    assertThat(orderDto.id())
                            .isEqualTo(ORDER_ID);

                    assertThat(orderDto.totalSum())
                            .isEqualTo(expectedItem.getPrice() * 3L);

                    assertThat(orderDto.items()).hasSize(1);

                    var actualItem = orderDto.items().getFirst();

                    assertThat(actualItem.count()).isEqualTo(3);

                    assertThat(actualItem.id())
                            .isEqualTo(expectedItem.getId());

                    assertThat(actualItem.price())
                            .isEqualTo(expectedItem.getPrice());

                    assertThat(actualItem.description())
                            .isEqualTo(expectedItem.getDescription());

                    assertThat(actualItem.title())
                            .isEqualTo(expectedItem.getTitle());

                    assertThat(actualItem.imgPath())
                            .isEqualTo(
                                    "/items/" + expectedItem.getId() + "/image"
                            );
                })
                .verifyComplete();
    }

    @Test
    void findById_shouldThrowWhenOrderNotFound() {
        when(orderRepository.findByIdAndUserIdAndStatus(
                ORDER_ID,
                USER_ID,
                OrderStatus.COMPLETED))
                .thenReturn(Mono.empty());

        StepVerifier.create(orderService.findById(USER_ID, ORDER_ID))
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception ->
                                                assertThat(exception.getStatusCode())
                                                        .isEqualTo(NOT_FOUND)
                                ))
                .verify();
    }
}
package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.dto.OrderDto;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.model.OrderItem;
import ru.yandex.practicum.mymarket.payment.dto.PaymentResponse;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@ExtendWith(MockitoExtension.class)
public class OrderServiceImplTest {

    private static final Long ORDER_ID = 1L;

    private final TestDataFactory testData =
            new TestDataFactory();

    @Mock OrderRepository orderRepository;

    @Mock OrderItemRepository orderItemRepository;

    @Mock CartItemRepository cartItemRepository;

    @Mock ItemService itemService;

    @InjectMocks OrderServiceImpl orderService;

    @Mock
    private PaymentClientService paymentClientService;

    @Test
    void buy_shouldCreateOrderAndClearCart() {
        // Arrange
        var item1 = testData.createItem(1L);
        var item2 = testData.createItem(2L);

        var cartItem1 = mock(CartItem.class);
        var cartItem2 = mock(CartItem.class);

        when(cartItem1.getItemId()).thenReturn(item1.getId());
        when(cartItem1.getCount()).thenReturn(2);

        when(cartItem2.getItemId()).thenReturn(item2.getId());
        when(cartItem2.getCount()).thenReturn(3);

        var cartItems = List.of(cartItem1, cartItem2);

        when(cartItemRepository.findAllForUpdate())
                .thenReturn(Flux.fromIterable(cartItems));

        when(itemService.findFreshById(item1.getId()))
                .thenReturn(Mono.just(item1));

        when(itemService.findFreshById(item2.getId()))
                .thenReturn(Mono.just(item2));

        long expectedTotalSum =
                item1.getPrice() * 2L + item2.getPrice() * 3L;

        var savedOrder = mock(Order.class);

        when(savedOrder.getId()).thenReturn(ORDER_ID);

        when(orderRepository.save(any(Order.class)))
                .thenReturn(Mono.just(savedOrder));

        when(orderItemRepository.saveAll(
                anyList()))
                .thenAnswer(invocation ->
                        Flux.fromIterable(
                                invocation.<List<OrderItem>>getArgument(0)
                        ));

        when(cartItemRepository.deleteAll(cartItems))
                .thenReturn(Mono.empty());

        when(paymentClientService.makePayment(any(BigDecimal.class)))
                .thenReturn(Mono.just(
                        new PaymentResponse()
                                .success(true)
                                .balance(BigDecimal.valueOf(10000))
                ));

        // Act & Assert
        StepVerifier.create(orderService.buy())
                .expectNext(ORDER_ID)
                .verifyComplete();

        ArgumentCaptor<Order> captor =
                ArgumentCaptor.forClass(Order.class);

        verify(orderRepository).save(captor.capture());

        Order order = captor.getValue();

        assertThat(order.getTotalSum())
                .isEqualTo(expectedTotalSum);

        verify(orderItemRepository).saveAll(
                org.mockito.ArgumentMatchers
                        .<List<OrderItem>>argThat(items -> {
                            assertThat(items).hasSize(2);

                            assertThat(items)
                                    .extracting(
                                            OrderItem::getOrderId,
                                            OrderItem::getItemId,
                                            OrderItem::getCount,
                                            OrderItem::getPrice
                                    )
                                    .containsExactly(
                                            tuple(ORDER_ID, item1.getId(),
                                                    2, item1.getPrice()),
                                            tuple(ORDER_ID, item2.getId(),
                                                    3, item2.getPrice())
                                    );

                            return true;
                        })
        );

        verify(cartItemRepository).deleteAll(cartItems);
    }

    @Test
    void buy_shouldThrowWhenCartIsEmpty() {
        // Arrange
        when(cartItemRepository.findAllForUpdate())
                .thenReturn(Flux.empty());

        // Act & Assert
        StepVerifier.create(orderService.buy())
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception ->
                                                assertThat(exception.getStatusCode())
                                                        .isEqualTo(BAD_REQUEST)
                                ))
                .verify();

        verifyNoInteractions(orderRepository, orderItemRepository);

        verify(cartItemRepository, never())
                .deleteAll(anyList());
    }

    @Test
    void findAll_shouldReturnOrders() {
        // Arrange
        var item1 = testData.createItem(1L);
        var item2 = testData.createItem(2L);

        var order1 = testData.createOrder(1L, item1, 2);
        var order2 = testData.createOrder(2L, item2, 3);

        var orderItem1 = new OrderItem(1L, item1, 2);
        var orderItem2 = new OrderItem(2L, item2, 3);

        when(orderRepository.findAll())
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
        StepVerifier.create(orderService.findAll().collectList())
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
        when(orderRepository.findAll())
                .thenReturn(Flux.empty());

        StepVerifier.create(orderService.findAll())
                .verifyComplete();
    }

    @Test
    void findById_shouldReturnOrder() {
        // Arrange
        var expectedItem = testData.createItem(1L);

        var expectedOrder =
                testData.createOrder(ORDER_ID, expectedItem, 3);

        var orderItem =
                new OrderItem(ORDER_ID, expectedItem, 3);

        when(orderRepository.findById(ORDER_ID))
                .thenReturn(Mono.just(expectedOrder));

        when(orderItemRepository.findAllByOrderId(ORDER_ID))
                .thenReturn(Flux.just(orderItem));

        when(itemService.findById(expectedItem.getId()))
                .thenReturn(Mono.just(expectedItem));

        // Act & Assert
        StepVerifier.create(orderService.findById(ORDER_ID))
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
        when(orderRepository.findById(ORDER_ID))
                .thenReturn(Mono.empty());

        StepVerifier.create(orderService.findById(ORDER_ID))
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

    @ParameterizedTest
    @EnumSource(
            value = HttpStatus.class,
            names = {"CONFLICT", "SERVICE_UNAVAILABLE"}
    )
    void buy_shouldPreserveCartWhenPaymentFails(HttpStatus status) {
        var item = testData.createItem(1L);
        var cartItem = mock(CartItem.class);

        when(cartItem.getItemId()).thenReturn(item.getId());
        when(cartItem.getCount()).thenReturn(2);

        when(cartItemRepository.findAllForUpdate())
                .thenReturn(Flux.just(cartItem));

        when(itemService.findFreshById(item.getId()))
                .thenReturn(Mono.just(item));

        var amount = BigDecimal.valueOf(item.getPrice() * 2L);

        when(paymentClientService.makePayment(amount))
                .thenReturn(Mono.error(
                        new ResponseStatusException(status)
                ));

        StepVerifier.create(orderService.buy())
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception -> assertThat(
                                                exception.getStatusCode()
                                        ).isEqualTo(status)
                                ))
                .verify();

        verify(paymentClientService).makePayment(amount);

        verifyNoInteractions(
                orderRepository,
                orderItemRepository
        );

        verify(cartItemRepository, never())
                .deleteAll(anyList());
    }
}
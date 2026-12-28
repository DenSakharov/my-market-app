package ru.yandex.practicum.mymarket.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.dto.OrderDto;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.model.OrderItem;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;

@Service
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ItemService itemService;
    private final CheckoutService checkoutService;

    public OrderServiceImpl(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            ItemService itemService,
            CheckoutService checkoutService
    ) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.itemService = itemService;
        this.checkoutService = checkoutService;
    }

    @Override
    @Transactional(readOnly = true)
    public Flux<OrderDto> findAll(Long userId) {
        return orderRepository
                .findAllByUserIdAndStatus(
                        userId,
                        OrderStatus.COMPLETED)
                .concatMap(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Mono<OrderDto> findById(Long userId, Long id) {
        return orderRepository
                .findByIdAndUserIdAndStatus(
                        id,
                        userId,
                        OrderStatus.COMPLETED)
                .flatMap(this::toDto)
                .switchIfEmpty(Mono.error(
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Заказ не найден"
                        )));
    }

    @Override
    public Mono<Long> buy(Long userId) {
        return checkoutService.buy(userId);
    }

    private Mono<OrderDto> toDto(Order order) {
        return orderItemRepository
                .findAllByOrderId(order.getId())
                .concatMap(this::toItemDto)
                .collectList()
                .map(items -> new OrderDto(
                        order.getId(),
                        items,
                        order.getTotalSum()
                ));
    }

    private Mono<ItemDto> toItemDto(OrderItem orderItem) {
        return itemService.findById(orderItem.getItemId())
                .map(item -> new ItemDto(
                        item.getId(),
                        orderItem.getTitle(),
                        item.getDescription(),
                        "/items/" + item.getId() + "/image",
                        orderItem.getPrice(),
                        orderItem.getCount()
                ));
    }
}
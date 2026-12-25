package ru.yandex.practicum.mymarket.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.function.Tuple2;
import reactor.util.function.Tuples;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.dto.OrderDto;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.model.OrderItem;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;

import java.math.BigDecimal;
import java.util.List;

@Service
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final CartItemRepository cartItemRepository;
    private final ItemService itemService;
    private final PaymentClientService paymentClientService;

    public OrderServiceImpl(
            OrderRepository orderRepository, OrderItemRepository orderItemRepository,
            CartItemRepository cartItemRepository, ItemService itemService, PaymentClientService paymentClientService) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.cartItemRepository = cartItemRepository;
        this.itemService = itemService;
        this.paymentClientService = paymentClientService;
    }

    @Override
    @Transactional(readOnly = true)
    public Flux<OrderDto> findAll() {
        return orderRepository.findAll()
                .concatMap(this::toDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Mono<OrderDto> findById(Long id) {
        return orderRepository.findById(id)
                .flatMap(this::toDto)
                .switchIfEmpty(Mono.error(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Заказ не найден"
                )));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Mono<Long> buy() {
        return cartItemRepository.findAllForUpdate()
                .switchIfEmpty(Mono.error(() ->
                        new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Корзина пуста")))
                .collectList()
                .flatMap(cartItems ->
                        loadPositions(cartItems)
                                .flatMap(positions ->
                                        payForOrder(positions)
                                                .then(Mono.defer(() ->
                                                        createOrder(positions))))
                                .flatMap(orderId ->
                                        cartItemRepository.deleteAll(cartItems)
                                                .thenReturn(orderId))
                );
    }

    private Mono<List<Tuple2<Item, Integer>>> loadPositions(
            List<CartItem> cartItems) {
        return Flux.fromIterable(cartItems)
                .concatMap(cartItem ->
                        itemService.findFreshById(cartItem.getItemId())
                                .map(item -> Tuples.of(
                                        item,
                                        cartItem.getCount()
                                ))
                )
                .collectList();
    }

    private Mono<Long> createOrder(
            List<Tuple2<Item, Integer>> positions
    ) {
        long totalSum = calculateTotalSum(positions);

        var order = new Order(totalSum);

        return orderRepository.save(order)
                .flatMap(savedOrder ->
                        saveOrderItems(savedOrder.getId(), positions)
                                .thenReturn(savedOrder.getId()));
    }

    private Mono<Void> saveOrderItems(
            Long orderId,
            List<Tuple2<Item, Integer>> positions) {
        var orderItems = positions.stream()
                .map(tuple -> new OrderItem(
                        orderId,
                        tuple.getT1(),
                        tuple.getT2()
                ))
                .toList();

        return orderItemRepository.saveAll(orderItems)
                .then();
    }

    private Mono<OrderDto> toDto(Order order) {
        return orderItemRepository.findAllByOrderId(order.getId())
                .concatMap(this::toItemDto)
                .collectList()
                .map(itemDtos -> new OrderDto(
                        order.getId(),
                        itemDtos,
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

    private long calculateTotalSum(
            List<Tuple2<Item, Integer>> positions
    ) {
        return positions.stream()
                .mapToLong(tuple ->
                        tuple.getT1().getPrice() * tuple.getT2())
                .sum();
    }

    private Mono<Void> payForOrder(
            List<Tuple2<Item, Integer>> positions
    ) {
        BigDecimal amount = BigDecimal.valueOf(
                calculateTotalSum(positions));

        return paymentClientService.makePayment(amount)
                .switchIfEmpty(Mono.error(() ->
                        new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "Платёжный сервис вернул пустой ответ")))
                .flatMap(response -> {
                    if (!Boolean.TRUE.equals(response.getSuccess())) {
                        return Mono.error(new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Оплата не выполнена"));
                    }

                    return Mono.<Void>empty();
                });
    }
}
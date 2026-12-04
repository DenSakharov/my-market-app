package ru.yandex.practicum.mymarket.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.dto.OrderDto;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;

import java.util.List;

@Service
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final CartItemRepository cartItemRepository;

    public OrderServiceImpl(
            OrderRepository orderRepository,
            CartItemRepository cartItemRepository) {
        this.orderRepository = orderRepository;
        this.cartItemRepository = cartItemRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderDto> findAll() {
        return orderRepository.findAll()
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDto findById(Long id) {
        var order = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Заказ не найден"
                ));

        return toDto(order);
    }

    @Override
    @Transactional
    public Long buy() {
        var cartItems = cartItemRepository.findAll();

        if (cartItems.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Корзина пуста"
            );
        }

        var order = new Order();

        for (var cartItem : cartItems) {
            order.addItem(cartItem.getItem(), cartItem.getCount());
        }

        var savedOrder = orderRepository.save(order);

        cartItemRepository.deleteAll(cartItems);

        return savedOrder.getId();
    }

    private OrderDto toDto(Order order) {
        return new OrderDto(
                order.getId(),
                order.getItems().stream()
                        .map(orderItem -> {
                            var item = orderItem.getItem();
                            return new ItemDto(
                                    item.getId(),
                                    orderItem.getTitle(),
                                    item.getDescription(),
                                    "/items/" + item.getId() + "/image",
                                    orderItem.getPrice(),
                                    orderItem.getCount());
                            })
                        .toList(),
                order.getTotalSum()
        );
    }
}
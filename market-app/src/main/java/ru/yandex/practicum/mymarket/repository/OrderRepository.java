package ru.yandex.practicum.mymarket.repository;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.model.Order;
import ru.yandex.practicum.mymarket.model.OrderStatus;

public interface OrderRepository
        extends ReactiveCrudRepository<Order, Long> {

    Flux<Order> findAllByUserIdAndStatus(
            Long userId,
            OrderStatus status
    );

    Mono<Order> findByIdAndUserIdAndStatus(
            Long id,
            Long userId,
            OrderStatus status
    );

    Mono<Order> findFirstByUserIdAndStatus(
            Long userId,
            OrderStatus status
    );

    Mono<Order> findByIdAndUserId(
            Long id,
            Long userId
    );
}
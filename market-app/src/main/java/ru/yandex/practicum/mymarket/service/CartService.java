package ru.yandex.practicum.mymarket.service;

import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CartDto;
import ru.yandex.practicum.mymarket.model.CartAction;

public interface CartService {

    Mono<Void> updateCart(
            Long userId,
            Long itemId,
            CartAction action
    );

    Mono<CartDto> getCart(Long userId);
}
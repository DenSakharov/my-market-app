package ru.yandex.practicum.mymarket.service;

import ru.yandex.practicum.mymarket.dto.CartDto;
import ru.yandex.practicum.mymarket.model.CartAction;

public interface CartService {

    void updateCart(Long itemId, CartAction action);

    CartDto getCart();
}
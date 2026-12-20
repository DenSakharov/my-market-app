package ru.yandex.practicum.mymarket.service;

import ru.yandex.practicum.mymarket.dto.OrderDto;

import java.util.List;

public interface OrderService {

    List<OrderDto> findAll();

    OrderDto findById(Long id);

    Long buy();
}
package ru.yandex.practicum.mymarket.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ru.yandex.practicum.mymarket.model.Item;

public interface ItemRepositoryCustom {
    Page<Item> search(String search, Pageable pageable);
}
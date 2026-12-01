package ru.yandex.practicum.mymarket.service;

import org.springframework.data.domain.Page;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;

public interface ItemService {
    Page<ItemDto> findItems(String search, ItemSort sort, int pageNumber, int pageSize);

    Item findById(Long id);

    ItemDto findItemDtoById(Long id);

    void createItem(CreateItemRequest request);
}
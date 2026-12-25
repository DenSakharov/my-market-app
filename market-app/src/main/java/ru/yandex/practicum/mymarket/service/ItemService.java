package ru.yandex.practicum.mymarket.service;

import org.springframework.data.domain.Page;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;

public interface ItemService {

    Mono<Page<ItemDto>> findItems(
            String search,
            ItemSort sort,
            int pageNumber,
            int pageSize
    );

    Mono<Item> findById(Long id);

    Mono<ItemDto> findItemDtoById(Long id);

    Mono<Void> createItem(CreateItemRequest request);

    Mono<Item> findFreshById(Long id);
}
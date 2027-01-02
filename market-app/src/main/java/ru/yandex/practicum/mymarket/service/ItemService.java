package ru.yandex.practicum.mymarket.service;

import org.springframework.data.domain.Page;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;

import java.util.Optional;

public interface ItemService {

    Mono<Page<ItemDto>> findItems(
            String search,
            ItemSort sort,
            int pageNumber,
            int pageSize,
            Optional<Long> userId
    );

    Mono<Item> findById(Long id);

    Mono<Item> findFreshById(Long id);

    Mono<ItemDto> findItemDtoById(
            Long id,
            Optional<Long> userId
    );

    Mono<Void> createItem(CreateItemRequest request);
}
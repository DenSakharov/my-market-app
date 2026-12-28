package ru.yandex.practicum.mymarket.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.yandex.practicum.mymarket.dto.CatalogItem;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;

import java.util.List;
import java.util.Map;

@Service
public class ItemServiceImpl implements ItemService {
    private final ItemRepository itemRepository;
    private final CartItemRepository cartItemRepository;
    private final ImageValidationService imageValidationService;
    private final ItemCacheService itemCacheService;
    private final int maxImageSize;

    public ItemServiceImpl(
            ItemRepository itemRepository,
            CartItemRepository cartItemRepository,
            ImageValidationService imageValidationService,
            ItemCacheService itemCacheService,
            @Value("${app.image.max-size}") DataSize maxImageSize) {
        this.itemRepository = itemRepository;
        this.cartItemRepository = cartItemRepository;
        this.imageValidationService = imageValidationService;
        this.itemCacheService = itemCacheService;
        this.maxImageSize = Math.toIntExact(maxImageSize.toBytes());
    }

    @Override
    public Mono<Page<ItemDto>> findItems(
            String search,
            ItemSort sort,
            int pageNumber,
            int pageSize) {

        Sort itemSort = switch (sort) {
            case ALPHA -> Sort.by("title").ascending();
            case PRICE -> Sort.by("price").ascending();
            case NO -> Sort.unsorted();
        };

        Pageable pageable = PageRequest.of(
                pageNumber - 1,
                pageSize,
                itemSort
        );

        return itemCacheService.getPage(
                        search,
                        sort,
                        pageNumber,
                        pageSize,
                        () -> itemRepository.findItems(search, pageable)
                                .map(page ->
                                        new ItemCacheService.CachedPage(
                                                page.getContent()
                                                        .stream()
                                                        .map(this::toCatalogDto)
                                                        .toList(),
                                                page.getTotalElements()
                                        ))
                )
                .flatMap(cachedPage -> {
                    List<Long> itemIds = cachedPage.items()
                            .stream()
                            .map(ItemDto::id)
                            .toList();

                    return getItemCounts(itemIds)
                            .map(counts -> {
                                List<ItemDto> items = cachedPage.items()
                                        .stream()
                                        .map(item -> new ItemDto(
                                                item.id(),
                                                item.title(),
                                                item.description(),
                                                item.imgPath(),
                                                item.price(),
                                                counts.getOrDefault(
                                                        item.id(), 0)
                                        ))
                                        .toList();

                                return new PageImpl<>(
                                        items,
                                        pageable,
                                        cachedPage.totalElements()
                                );
                            });
                });
    }

    @Override
    public Mono<Item> findById(Long id) {
        return itemCacheService.getItem(
                id,
                () -> findFreshById(id)
        );
    }

    @Override
    public Mono<Item> findFreshById(Long id) {
        return itemRepository.findById(id)
                .switchIfEmpty(Mono.error(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Товар не найден"
                        )));
    }

    @Override
    public Mono<ItemDto> findItemDtoById(Long id) {
        return findById(id)
                .flatMap(this::toItemDto);
    }

    @Override
    public Mono<Void> createItem(CreateItemRequest request) {
        return readImage(request.getImage())
                .flatMap(bytes -> Mono.fromCallable(() -> {

                    String contentType =
                            imageValidationService.validateImage(bytes);

                    return new Item(
                            request.getTitle().trim(),
                            request.getDescription().trim(),
                            bytes,
                            contentType,
                            request.getPrice()
                    );

                }).subscribeOn(Schedulers.boundedElastic()))
                .flatMap(itemRepository::save)
                .then(Mono.defer(itemCacheService::invalidatePages));
    }

    private Mono<ItemDto> toItemDto(Item item) {
        return getItemCount(item.getId())
                .map(count -> new ItemDto(
                        item.getId(),
                        item.getTitle(),
                        item.getDescription(),
                        "/items/" + item.getId() + "/image",
                        item.getPrice(),
                        count
                ));
    }

    private Mono<Integer> getItemCount(Long itemId) {
        return cartItemRepository.findByItemId(itemId)
                .map(CartItem::getCount)
                .defaultIfEmpty(0);
    }

    private Mono<Map<Long, Integer>> getItemCounts(
            List<Long> itemIds) {

        if (itemIds.isEmpty()) {
            return Mono.just(Map.of());
        }

        return cartItemRepository
                .findAllByItemIdIn(itemIds)
                .collectMap(
                        CartItem::getItemId,
                        CartItem::getCount
                );
    }

    private Mono<byte[]> readImage(FilePart image) {
        if (image == null) {
            return Mono.error(
                    new IllegalArgumentException("Выберите файл изображения")
            );
        }

        return DataBufferUtils.join(image.content(), maxImageSize)
                .map(buffer -> {
                    try {
                        byte[] bytes = new byte[buffer.readableByteCount()];
                        buffer.read(bytes);
                        return bytes;
                    } finally {
                        DataBufferUtils.release(buffer);
                    }
                })
                .switchIfEmpty(Mono.error(() ->
                        new IllegalArgumentException("Выберите файл изображения")
                ));
    }

    private ItemDto toCatalogDto(CatalogItem item) {
        return new ItemDto(
                item.id(),
                item.title(),
                item.description(),
                "/items/" + item.id() + "/image",
                item.price(),
                0
        );
    }
}
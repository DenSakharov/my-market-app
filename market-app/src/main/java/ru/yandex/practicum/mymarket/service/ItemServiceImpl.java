package ru.yandex.practicum.mymarket.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;

@Service
public class ItemServiceImpl implements ItemService {
    private final ItemRepository itemRepository;
    private final CartItemRepository cartItemRepository;
    private final ImageValidationService imageValidationService;
    private final int maxImageSize;

    public ItemServiceImpl(
            ItemRepository itemRepository,
            CartItemRepository cartItemRepository,
            ImageValidationService imageValidationService,
            @Value("${app.image.max-size}") DataSize maxImageSize) {
        this.itemRepository = itemRepository;
        this.cartItemRepository = cartItemRepository;
        this.imageValidationService = imageValidationService;
        this.maxImageSize = Math.toIntExact(maxImageSize.toBytes());
    }

    @Override
    @Transactional(readOnly = true)
    public Mono<Page<ItemDto>> findItems(String search, ItemSort sort, int pageNumber, int pageSize) {
        Sort itemSort = switch (sort) {
            case ALPHA -> Sort.by("title").ascending();
            case PRICE -> Sort.by("price").ascending();
            case NO -> Sort.unsorted();
        };

        Pageable pageable = PageRequest.of(pageNumber - 1, pageSize, itemSort);

        return itemRepository.findItems(search, pageable)
                .flatMap(page -> Flux.fromIterable(page.getContent())
                        .concatMap(this::toItemDto)
                        .collectList()
                        .map(items -> new PageImpl<>(
                                items,
                                page.getPageable(),
                                page.getTotalElements()
                        )));
    }

    @Override
    @Transactional(readOnly = true)
    public Mono<Item> findById(Long id) {
        return itemRepository.findById(id)
                .switchIfEmpty(Mono.error(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Товар не найден"
                )));
    }

    @Override
    @Transactional(readOnly = true)
    public Mono<ItemDto> findItemDtoById(Long id) {
        return findById(id)
                .flatMap(this::toItemDto);
    }

    @Override
    @Transactional
    public Mono<Void> createItem(CreateItemRequest request) {
        return readImage(request.getImage())
                .flatMap(bytes -> Mono.fromCallable(() -> {
                    String contentType = imageValidationService.validateImage(bytes);

                    return new Item(
                            request.getTitle().trim(),
                            request.getDescription().trim(),
                            bytes,
                            contentType,
                            request.getPrice()
                    );
                }).subscribeOn(Schedulers.boundedElastic()))
                .flatMap(itemRepository::save)
                .then();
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
}
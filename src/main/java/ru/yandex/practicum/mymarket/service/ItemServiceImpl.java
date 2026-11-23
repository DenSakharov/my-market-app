package ru.yandex.practicum.mymarket.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.repository.ItemRepository;

import java.io.IOException;

@Service
public class ItemServiceImpl implements ItemService {
    private final ItemRepository itemRepository;

    public ItemServiceImpl(ItemRepository itemRepository) {
        this.itemRepository = itemRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ItemDto> findItems(String search, ItemSort sort, int pageNumber, int pageSize) {
        Sort jpaSort = switch (sort) {
            case ALPHA -> Sort.by("title").ascending();
            case PRICE -> Sort.by("price").ascending();
            case NO -> Sort.unsorted();
        };

        Pageable pageable = PageRequest.of(pageNumber - 1, pageSize, jpaSort);

        return itemRepository.search(search, pageable)
                .map(item -> new ItemDto(
                        item.getId(),
                        item.getTitle(),
                        item.getDescription(),
                        "/items/" + item.getId() + "/image",
                        item.getPrice(),
                        0
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public Item findById(Long id) {
        return itemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Товар не найден"
                ));
    }

    @Override
    @Transactional
    public void createItem(CreateItemRequest request) {
        MultipartFile image = request.getImage();

        if (image == null || image.isEmpty()) {
            throw new IllegalArgumentException("Необходимо выбрать изображение");
        }

        try {
            Item item = new Item(
                    request.getTitle().trim(),
                    request.getDescription().trim(),
                    image.getBytes(),
                    image.getContentType(),
                    request.getPrice()
            );

            itemRepository.save(item);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать изображение", e);
        }
    }
}
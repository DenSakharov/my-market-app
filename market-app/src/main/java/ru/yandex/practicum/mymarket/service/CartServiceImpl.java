package ru.yandex.practicum.mymarket.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CartDto;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;

@Service
public class CartServiceImpl implements CartService {

    private final CartItemRepository cartItemRepository;
    private final ItemService itemService;

    public CartServiceImpl(
            CartItemRepository cartItemRepository,
            ItemService itemService
    ) {
        this.cartItemRepository = cartItemRepository;
        this.itemService = itemService;
    }

    @Override
    @Transactional
    public Mono<Void> updateCart(Long itemId, CartAction action) {
        return switch (action) {
            case PLUS -> incrementItem(itemId);
            case MINUS -> decrementItem(itemId);
            case DELETE -> deleteItem(itemId);
        };
    }

    @Override
    @Transactional(readOnly = true)
    public Mono<CartDto> getCart() {
        return cartItemRepository.findAll()
                .concatMap(this::toItemDto)
                .collectList()
                .map(itemDtos -> {
                    var total = itemDtos.stream()
                            .mapToLong(item -> item.price() * item.count())
                            .sum();

                    return new CartDto(itemDtos, total);
                });
    }

    private Mono<Void> incrementItem(Long itemId) {
        return cartItemRepository.findByItemId(itemId)
                .flatMap(cartItem -> {
                    cartItem.increment();
                    return cartItemRepository.save(cartItem);
                })
                .switchIfEmpty(Mono.defer(() ->
                        itemService.findById(itemId)
                                .flatMap(item -> cartItemRepository.save(new CartItem(itemId)))
                ))
                .then();
    }

    private Mono<Void> decrementItem(Long itemId) {
        return cartItemRepository.findByItemId(itemId)
                .flatMap(cartItem -> {
                    if (cartItem.getCount() == 1) {
                        return cartItemRepository.delete(cartItem);
                    }

                    cartItem.decrement();
                    return cartItemRepository.save(cartItem).then();
                });
    }

    private Mono<Void> deleteItem(Long itemId) {
        return cartItemRepository.findByItemId(itemId)
                .flatMap(cartItemRepository::delete);
    }

    private Mono<ItemDto> toItemDto(CartItem cartItem) {
        return itemService.findById(cartItem.getItemId())
                .map(item -> new ItemDto(
                        item.getId(),
                        item.getTitle(),
                        item.getDescription(),
                        "/items/" + item.getId() + "/image",
                        item.getPrice(),
                        cartItem.getCount()
                ));
    }
}
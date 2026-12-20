package ru.yandex.practicum.mymarket.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.mymarket.dto.CartDto;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.Item;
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
    public void updateCart(Long itemId, CartAction action) {

        var cartItem = cartItemRepository.findByItem_Id(itemId);

        switch (action) {
            case PLUS -> {
                if (cartItem.isPresent()) {
                    cartItem.get().increment();
                } else {
                    Item item = itemService.findById(itemId);
                    cartItemRepository.save(new CartItem(item));
                }
            }

            case MINUS -> cartItem.ifPresent(item -> {
                if (item.getCount() == 1) {
                    cartItemRepository.delete(item);
                } else {
                    item.decrement();
                }
            });

            case DELETE ->
                    cartItem.ifPresent(cartItemRepository::delete);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public CartDto getCart() {
        var cartItems = cartItemRepository.findAll();

        var itemDtos = cartItems.stream()
                .map(cartItem -> {
                    var item = cartItem.getItem();
                    return new ItemDto(
                            item.getId(),
                            item.getTitle(),
                            item.getDescription(),
                            "/items/" + item.getId() + "/image",
                            item.getPrice(),
                            cartItem.getCount());
                })
                .toList();

        var total = itemDtos.stream()
                .mapToLong(item -> item.price() * item.count())
                .sum();

        return new CartDto(itemDtos, total);
    }
}
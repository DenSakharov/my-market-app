package ru.yandex.practicum.mymarket.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CartDto;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.exception.CartOverflowException;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.model.OrderStatus;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.OrderRepository;

@Service
public class CartServiceImpl implements CartService {

    private final CartItemRepository cartItemRepository;
    private final ItemService itemService;
    private final OrderRepository orderRepository;

    public CartServiceImpl(
            CartItemRepository cartItemRepository,
            ItemService itemService, OrderRepository orderRepository
    ) {
        this.cartItemRepository = cartItemRepository;
        this.itemService = itemService;
        this.orderRepository = orderRepository;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Mono<Void> updateCart(Long itemId, CartAction action) {
        return cartItemRepository.lockCart()
                .switchIfEmpty(Mono.error(
                        new IllegalStateException("Cart lock is missing")
                ))
                .then(Mono.defer(() ->
                        orderRepository.findFirstByStatus(OrderStatus.PENDING)
                                .switchIfEmpty(Mono.defer(() ->
                                        orderRepository.findFirstByStatus(
                                                OrderStatus.REVIEW_REQUIRED)))
                                .hasElement()))
                .flatMap(pending -> {
                    if (pending) {
                        return Mono.error(new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Текущая покупка не завершена или требует проверки"
                        ));
                    }

                    return switch (action) {
                        case PLUS -> validateCartIncrement(itemId)
                                .then(Mono.defer(() -> incrementItem(itemId)));
                        case MINUS -> decrementItem(itemId);
                        case DELETE -> deleteItem(itemId);
                    };
                });
    }

    @Override
    @Transactional(readOnly = true)
    public Mono<CartDto> getCart() {
        return cartItemRepository.findAll()
                .concatMap(this::toItemDto)
                .collectList()
                .map(itemDtos -> {
                    try {
                        long total = itemDtos.stream()
                                .mapToLong(item -> Math.multiplyExact(
                                        item.price(),
                                        (long) item.count()))
                                .reduce(0L, Math::addExact);

                        return new CartDto(itemDtos, total);
                    } catch (ArithmeticException e) {
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Сумма корзины слишком велика",
                                e
                        );
                    }
                });
    }

    private Mono<Void> incrementItem(Long itemId) {
        return cartItemRepository.incrementItem(itemId)
                .flatMap(updated -> {
                    if (updated == 1) {
                        return Mono.<Void>empty();
                    }

                    return itemService.findFreshById(itemId)
                            .flatMap(item -> cartItemRepository.save(
                                    new CartItem(itemId)))
                            .then();
                });
    }

    private Mono<Void> decrementItem(Long itemId) {
        return cartItemRepository.findByItemIdForUpdate(itemId)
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

    private Mono<Void> validateCartIncrement(Long itemId) {
        return getCart()
                .flatMap(cart -> itemService.findFreshById(itemId)
                        .switchIfEmpty(Mono.error(
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Товар не найден"
                                )
                        ))
                        .flatMap(item -> {
                            try {
                                Math.addExact(
                                        cart.total(),
                                        item.getPrice()
                                );

                                return Mono.<Void>empty();
                            } catch (ArithmeticException e) {
                                return Mono.error(new CartOverflowException(e));
                            }
                        }));
    }
}
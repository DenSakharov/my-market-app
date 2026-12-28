package ru.yandex.practicum.mymarket.repository;

import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.model.CartItem;

import java.util.Collection;

public interface CartItemRepository
        extends ReactiveCrudRepository<CartItem, Long> {

    Mono<CartItem> findByItemId(Long itemId);

    @Query("SELECT id FROM cart_lock WHERE id = 1 FOR UPDATE")
    Mono<Integer> lockCart();

    @Query("SELECT * FROM cart_items ORDER BY id FOR UPDATE")
    Flux<CartItem> findAllForUpdate();

    @Query("""
            SELECT *
            FROM cart_items
            WHERE item_id = :itemId
            FOR UPDATE
            """)
    Mono<CartItem> findByItemIdForUpdate(Long itemId);

    @Modifying
    @Query("""
        UPDATE cart_items
        SET count = count + 1
        WHERE item_id = :itemId
        """)
    Mono<Integer> incrementItem(Long itemId);

    Flux<CartItem> findAllByItemIdIn(Collection<Long> itemIds);
}
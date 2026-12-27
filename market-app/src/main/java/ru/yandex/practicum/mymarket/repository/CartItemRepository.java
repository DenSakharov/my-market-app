package ru.yandex.practicum.mymarket.repository;

import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.model.CartItem;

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
            INSERT INTO cart_items (item_id, count)
            VALUES (:itemId, 1)
            ON CONFLICT (item_id)
            DO UPDATE SET count = cart_items.count + 1
            """)
    Mono<Integer> incrementItem(Long itemId);
}
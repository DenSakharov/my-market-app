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

    Flux<CartItem> findAllByUserId(Long userId);

    Mono<CartItem> findByUserIdAndItemId(
            Long userId,
            Long itemId
    );

    @Modifying
    @Query("""
            INSERT INTO cart_lock (user_id)
            VALUES (:userId)
            """)
    Mono<Integer> createCartLock(Long userId);

    @Query("""
            SELECT user_id
            FROM cart_lock
            WHERE user_id = :userId
            FOR UPDATE
            """)
    Mono<Long> lockCart(Long userId);

    @Query("""
            SELECT *
            FROM cart_items
            WHERE user_id = :userId
            ORDER BY id
            FOR UPDATE
            """)
    Flux<CartItem> findAllForUpdate(Long userId);

    @Query("""
            SELECT *
            FROM cart_items
            WHERE user_id = :userId
              AND item_id = :itemId
            FOR UPDATE
            """)
    Mono<CartItem> findByItemIdForUpdate(
            Long userId,
            Long itemId
    );

    @Modifying
    @Query("""
            UPDATE cart_items
            SET count = count + 1
            WHERE user_id = :userId
              AND item_id = :itemId
            """)
    Mono<Integer> incrementItem(
            Long userId,
            Long itemId
    );

    Flux<CartItem> findAllByUserIdAndItemIdIn(
            Long userId,
            Collection<Long> itemIds
    );

    @Modifying
    @Query("""
            DELETE FROM cart_items
            WHERE user_id = :userId
            """)
    Mono<Void> deleteAllByUserId(Long userId);
}
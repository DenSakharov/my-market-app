package ru.yandex.practicum.mymarket.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.r2dbc.convert.R2dbcConverter;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.model.Item;

@Repository
public class ItemRepositoryCustomImpl implements ItemRepositoryCustom {
    private final DatabaseClient databaseClient;
    private final R2dbcConverter converter;

    public ItemRepositoryCustomImpl(
            DatabaseClient databaseClient,
            R2dbcConverter converter) {
        this.databaseClient = databaseClient;
        this.converter = converter;
    }

    @Override
    public Mono<Page<Item>> findItems(String search, Pageable pageable) {
        String condition = """
        FROM items i
        WHERE (:search = '' OR
            LOWER(i.title) LIKE LOWER(CONCAT('%', :search, '%')) OR
            LOWER(i.description) LIKE LOWER(CONCAT('%', :search, '%')))
        """;

        String searchValue = search == null ? "" : search.trim();

        Flux<Item> items = databaseClient
                .sql("SELECT i.* " + condition + orderBy(pageable)
                        + " LIMIT :limit OFFSET :offset")
                .bind("search", searchValue)
                .bind("limit", pageable.getPageSize())
                .bind("offset", pageable.getOffset())
                .map((row, metadata) ->
                        converter.read(Item.class, row, metadata))
                .all();

        Mono<Long> total = databaseClient
                .sql("SELECT COUNT(*) " + condition)
                .bind("search", searchValue)
                .mapValue(Long.class)
                .one();

        return items.collectList()
                .flatMap(list -> total.map(count ->
                        new PageImpl<>(list, pageable, count)));
    }

    private String orderBy(Pageable pageable) {
        if (pageable.getSort().isUnsorted()) {
            return " order by i.id";
        }

        String property = pageable.getSort().iterator().next().getProperty();
        return switch (property) {
            case "title" -> " order by lower(i.title), i.id";
            case "price" -> " order by i.price, i.id";
            default -> " order by i.id";
        };
    }
}
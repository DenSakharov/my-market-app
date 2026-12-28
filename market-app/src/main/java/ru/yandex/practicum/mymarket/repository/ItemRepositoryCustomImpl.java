package ru.yandex.practicum.mymarket.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.CatalogItem;

@Repository
public class ItemRepositoryCustomImpl
        implements ItemRepositoryCustom {

    private final DatabaseClient databaseClient;

    public ItemRepositoryCustomImpl(
            DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    @Override
    public Mono<Page<CatalogItem>> findItems(
            String search,
            Pageable pageable) {

        String condition = """
                FROM items i
                WHERE (:search = '' OR
                    LOWER(i.title) LIKE
                        LOWER(CONCAT('%', :search, '%')) ESCAPE '!' OR
                    LOWER(i.description) LIKE
                        LOWER(CONCAT('%', :search, '%')) ESCAPE '!')
                """;

        String searchValue = escapeSearch(
                search == null ? "" : search.trim()
        );

        Flux<CatalogItem> items = databaseClient
                .sql("""
                        SELECT i.id, i.title, i.description, i.price
                        """ + condition + orderBy(pageable)
                        + " LIMIT :limit OFFSET :offset")
                .bind("search", searchValue)
                .bind("limit", pageable.getPageSize())
                .bind("offset", pageable.getOffset())
                .map((row, metadata) -> new CatalogItem(
                        row.get("id", Long.class),
                        row.get("title", String.class),
                        row.get("description", String.class),
                        row.get("price", Long.class)
                ))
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

    private String escapeSearch(String search) {
        return search
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
    }

    private String orderBy(Pageable pageable) {
        if (pageable.getSort().isUnsorted()) {
            return " order by i.id";
        }

        String property = pageable.getSort()
                .iterator().next().getProperty();

        return switch (property) {
            case "title" -> " order by lower(i.title), i.id";
            case "price" -> " order by i.price, i.id";
            default -> " order by i.id";
        };
    }
}
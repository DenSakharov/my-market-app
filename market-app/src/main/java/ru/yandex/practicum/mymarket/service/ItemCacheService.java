package ru.yandex.practicum.mymarket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class ItemCacheService {

    private static final Logger log =
            LoggerFactory.getLogger(ItemCacheService.class);

    private static final Duration TTL = Duration.ofMinutes(5);

    private final ReactiveStringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final String namespace;

    public ItemCacheService(
            ReactiveStringRedisTemplate redis,
            ObjectMapper objectMapper,
            @Value("${app.cache.enabled:true}") boolean enabled,
            @Value("${app.cache.namespace}") String namespace) {

        this.redis = redis;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.namespace = namespace;
    }

    public Mono<Item> getItem(
            Long id,
            Supplier<Mono<Item>> loader) {
        return getOrLoad(
                namespace + ":item:" + id,
                Item.class,
                loader
        );
    }

    public Mono<CachedPage> getPage(
            String search,
            ItemSort sort,
            int pageNumber,
            int pageSize,
            Supplier<Mono<CachedPage>> loader) {
        if (!enabled) {
            return Mono.defer(loader);
        }

        String encodedSearch = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                        (search == null ? "" : search.trim())
                                .getBytes(StandardCharsets.UTF_8)
                );

        return redis.opsForValue()
                .get(namespace + ":catalog:version")
                .defaultIfEmpty("initial")
                .onErrorResume(error -> {
                    log.warn("Redis unavailable: {}", error.getMessage());
                    return Mono.empty();
                })
                .flatMap(version -> {
                    String key = namespace + ":page:"
                            + version + ":"
                            + sort.name() + ":"
                            + pageNumber + ":"
                            + pageSize + ":"
                            + encodedSearch;

                    return getOrLoad(key, CachedPage.class, loader);
                })
                .switchIfEmpty(Mono.defer(loader));
    }

    private <T> Mono<T> getOrLoad(
            String key,
            Class<T> type,
            Supplier<Mono<T>> loader) {
        if (!enabled) {
            return Mono.defer(loader);
        }

        return redis.opsForValue()
                .get(key)
                .flatMap(json -> Mono.fromCallable(() ->
                                objectMapper.readValue(json, type))
                        .subscribeOn(Schedulers.boundedElastic()))
                .onErrorResume(error -> {
                    log.warn("Cache read failed: {}", error.getMessage());
                    return Mono.empty();
                })
                .switchIfEmpty(Mono.defer(loader)
                        .flatMap(value ->
                                write(key, value).thenReturn(value)));
    }

    private Mono<Void> write(String key, Object value) {
        return Mono.fromCallable(() ->
                        objectMapper.writeValueAsString(value))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(json ->
                        redis.opsForValue().set(key, json, TTL))
                .then()
                .onErrorResume(error -> {
                    log.warn("Cache write failed: {}", error.getMessage());
                    return Mono.empty();
                });
    }

    public Mono<Void> invalidatePages() {
        if (!enabled) {
            return Mono.empty();
        }

        return redis.opsForValue()
                .set(
                        namespace + ":catalog:version",
                        UUID.randomUUID().toString(),
                        Duration.ofDays(1)
                )
                .then()
                .onErrorResume(error -> {
                    log.warn("Cache invalidation failed: {}",
                            error.getMessage());
                    return Mono.empty();
                });
    }

    public record CachedPage(
            List<ItemDto> items,
            long totalElements
    ) {}
}
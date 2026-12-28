package ru.yandex.practicum.mymarket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ItemCacheServiceTest {

    private static final String ITEM_KEY =
            "mymarket:test:item:1";

    private static final String VERSION_KEY =
            "mymarket:test:catalog:version";

    @Mock
    private ReactiveStringRedisTemplate redis;

    @Mock
    private ReactiveValueOperations<String, String> operations;

    @Mock
    private Supplier<Mono<Item>> loader;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TestDataFactory testData = new TestDataFactory();

    private ItemCacheService cacheService;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(operations);

        cacheService = new ItemCacheService(
                redis,
                objectMapper,
                true,
                "mymarket:test"
        );
    }

    @Test
    void getItem_shouldReturnCachedItem() throws Exception {
        var item = testData.createItem(1L);

        when(operations.get(ITEM_KEY))
                .thenReturn(Mono.just(
                        objectMapper.writeValueAsString(item)
                ));

        StepVerifier.create(cacheService.getItem(1L, loader))
                .assertNext(actual ->
                        assertThat(actual)
                                .usingRecursiveComparison()
                                .isEqualTo(item))
                .verifyComplete();

        verifyNoInteractions(loader);
    }

    @Test
    void getItem_shouldLoadAndCacheItemOnMiss() throws Exception {
        var item = testData.createItem(1L);
        var json = objectMapper.writeValueAsString(item);

        when(operations.get(ITEM_KEY))
                .thenReturn(Mono.empty());

        when(loader.get())
                .thenReturn(Mono.just(item));

        when(operations.set(
                ITEM_KEY, json, Duration.ofMinutes(5)))
                .thenReturn(Mono.just(true));

        StepVerifier.create(cacheService.getItem(1L, loader))
                .expectNext(item)
                .verifyComplete();

        verify(loader).get();

        verify(operations).set(
                ITEM_KEY, json, Duration.ofMinutes(5));
    }

    @Test
    void getItem_shouldFallbackWhenRedisUnavailable() {
        var item = testData.createItem(1L);

        when(operations.get(ITEM_KEY))
                .thenReturn(Mono.error(
                        new IllegalStateException("Redis unavailable")
                ));

        when(loader.get())
                .thenReturn(Mono.just(item));

        when(operations.set(
                eq(ITEM_KEY),
                anyString(),
                eq(Duration.ofMinutes(5))))
                .thenReturn(Mono.error(
                        new IllegalStateException("Redis unavailable")
                ));

        StepVerifier.create(cacheService.getItem(1L, loader))
                .expectNext(item)
                .verifyComplete();

        verify(loader).get();
    }

    @Test
    void invalidatePages_shouldChangeCatalogVersion() {
        when(operations.set(
                eq(VERSION_KEY),
                anyString(),
                eq(Duration.ofDays(1))))
                .thenReturn(Mono.just(true));

        StepVerifier.create(cacheService.invalidatePages())
                .verifyComplete();

        verify(operations).set(
                eq(VERSION_KEY),
                anyString(),
                eq(Duration.ofDays(1)));
    }

    @Test
    void getPage_shouldReturnCachedPageWithoutLoadingFromDatabase()
            throws Exception {
        var page = new ItemCacheService.CachedPage(List.of(), 0L);

        var key = "mymarket:test:page:initial:NO:1:5:";

        when(operations.get("mymarket:test:catalog:version"))
                .thenReturn(Mono.empty());

        when(operations.get(key))
                .thenReturn(Mono.just(
                        objectMapper.writeValueAsString(page)
                ));

        StepVerifier.create(
                        cacheService.getPage(
                                "",
                                ItemSort.NO,
                                1,
                                5,
                                () -> Mono.error(new AssertionError(
                                        "Database must not be accessed on cache hit"
                                ))
                        )
                )
                .expectNext(page)
                .verifyComplete();

        verify(operations).get(key);
    }
}
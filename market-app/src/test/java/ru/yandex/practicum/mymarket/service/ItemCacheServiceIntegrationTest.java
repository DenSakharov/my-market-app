package ru.yandex.practicum.mymarket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.util.unit.DataSize;
import reactor.core.publisher.Flux;
import ru.yandex.practicum.mymarket.dto.CatalogItem;
import ru.yandex.practicum.mymarket.model.CartItem;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;

import java.util.Optional;

import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class ItemCacheServiceIntegrationTest {

    @Container
    static final GenericContainer<?> redis =
            new GenericContainer<>(
                    DockerImageName.parse("redis:7-alpine"))
                    .withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;
    private static ReactiveStringRedisTemplate redisTemplate;

    private final TestDataFactory testData = new TestDataFactory();

    @BeforeAll
    static void setUp() {
        var configuration = new RedisStandaloneConfiguration(
                redis.getHost(),
                redis.getMappedPort(6379)
        );

        connectionFactory =
                new LettuceConnectionFactory(configuration);

        connectionFactory.afterPropertiesSet();

        redisTemplate =
                new ReactiveStringRedisTemplate(connectionFactory);
    }

    @AfterAll
    static void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void getItem_shouldStoreAndReadItemFromRedis() {
        var namespace = "mymarket:test:" + UUID.randomUUID();
        var cacheService = createCacheService(namespace);
        var item = testData.createItem(1L);
        var loadCount = new AtomicInteger();

        StepVerifier.create(cacheService.getItem(1L, () -> {
                    loadCount.incrementAndGet();
                    return Mono.just(item);
                }))
                .expectNext(item)
                .verifyComplete();

        StepVerifier.create(cacheService.getItem(1L, () -> {
                    loadCount.incrementAndGet();
                    return Mono.just(item);
                }))
                .assertNext(actual -> assertThat(actual)
                        .usingRecursiveComparison()
                        .isEqualTo(item))
                .verifyComplete();

        assertThat(loadCount.get()).isEqualTo(1);

        StepVerifier.create(
                        redisTemplate.getExpire(namespace + ":item:1"))
                .assertNext(ttl -> {
                    assertThat(ttl).isPositive();
                    assertThat(ttl)
                            .isLessThanOrEqualTo(Duration.ofMinutes(5));
                })
                .verifyComplete();
    }

    @Test
    void getPage_shouldReloadPageAfterInvalidation() {
        var namespace = "mymarket:test:" + UUID.randomUUID();
        var cacheService = createCacheService(namespace);
        var loadCount = new AtomicInteger();

        var page = new ItemCacheService.CachedPage(
                List.of(), 0L);

        var result = Mono.defer(() -> cacheService.getPage(
                "",
                ItemSort.NO,
                1,
                5,
                () -> {
                    loadCount.incrementAndGet();
                    return Mono.just(page);
                }
        ));

        StepVerifier.create(result)
                .expectNext(page)
                .verifyComplete();

        StepVerifier.create(result)
                .expectNext(page)
                .verifyComplete();

        assertThat(loadCount.get()).isEqualTo(1);

        StepVerifier.create(cacheService.invalidatePages())
                .verifyComplete();

        StepVerifier.create(result)
                .expectNext(page)
                .verifyComplete();

        assertThat(loadCount.get()).isEqualTo(2);
    }

    @Test
    void getPage_shouldCacheDifferentQueriesSeparately() {
        var cacheService = createCacheService(
                "mymarket:test:" + UUID.randomUUID());

        var loadCount = new AtomicInteger();

        var firstPage = new ItemCacheService.CachedPage(
                List.of(), 10L);

        var secondPage = new ItemCacheService.CachedPage(
                List.of(), 20L);

        StepVerifier.create(cacheService.getPage(
                        "phone", ItemSort.NO, 1, 5,
                        () -> {
                            loadCount.incrementAndGet();
                            return Mono.just(firstPage);
                        }))
                .expectNext(firstPage)
                .verifyComplete();

        StepVerifier.create(cacheService.getPage(
                        "laptop", ItemSort.NO, 1, 5,
                        () -> {
                            loadCount.incrementAndGet();
                            return Mono.just(secondPage);
                        }))
                .expectNext(secondPage)
                .verifyComplete();

        StepVerifier.create(cacheService.getPage(
                        "phone", ItemSort.NO, 1, 5,
                        () -> Mono.error(new AssertionError(
                                "Page must be cached"))))
                .expectNext(firstPage)
                .verifyComplete();

        assertThat(loadCount.get()).isEqualTo(2);
    }

    @Test
    void getItem_shouldReloadItemAfterExpiration() {
        var namespace = "mymarket:test:" + UUID.randomUUID();
        var cacheService = createCacheService(namespace);
        var item = testData.createItem(1L);
        var loadCount = new AtomicInteger();

        var result = Mono.defer(() ->
                cacheService.getItem(1L, () -> {
                    loadCount.incrementAndGet();
                    return Mono.just(item);
                }));

        StepVerifier.create(result)
                .expectNext(item)
                .verifyComplete();

        StepVerifier.create(redisTemplate.expire(
                        namespace + ":item:1",
                        Duration.ZERO))
                .expectNext(true)
                .verifyComplete();

        StepVerifier.create(result)
                .expectNext(item)
                .verifyComplete();

        assertThat(loadCount.get()).isEqualTo(2);
    }

    @Test
    void getItem_shouldRecoverFromInvalidCachedJson() {
        var namespace = "mymarket:test:" + UUID.randomUUID();
        var cacheService = createCacheService(namespace);
        var item = testData.createItem(1L);
        var key = namespace + ":item:1";

        StepVerifier.create(redisTemplate.opsForValue()
                        .set(key, "invalid-json"))
                .expectNext(true)
                .verifyComplete();

        StepVerifier.create(cacheService.getItem(
                        1L, () -> Mono.just(item)))
                .expectNext(item)
                .verifyComplete();

        StepVerifier.create(cacheService.getItem(
                        1L,
                        () -> Mono.error(new AssertionError(
                                "Cache must be restored"))))
                .assertNext(actual -> assertThat(actual)
                        .usingRecursiveComparison()
                        .isEqualTo(item))
                .verifyComplete();
    }

    @Test
    void cachedCatalog_shouldKeepCartCountsIsolatedBetweenUsers() {
        var cacheService = createCacheService(
                "mymarket:test:" + UUID.randomUUID());

        var itemRepository = mock(ItemRepository.class);
        var cartItemRepository = mock(CartItemRepository.class);

        var itemService = new ItemServiceImpl(
                itemRepository,
                cartItemRepository,
                mock(ImageValidationService.class),
                cacheService,
                DataSize.ofMegabytes(5)
        );

        Long firstUserId = 1L;
        Long secondUserId = 2L;
        Long itemId = 1L;

        var catalogItem = new CatalogItem(
                itemId, "Товар", "Описание", 100L
        );

        var firstCartItem = new CartItem(firstUserId, itemId);
        firstCartItem.increment();

        var secondCartItem = new CartItem(secondUserId, itemId);

        when(itemRepository.findItems(eq(""), any(Pageable.class)))
                .thenAnswer(invocation -> Mono.just(
                        new PageImpl<>(
                                List.of(catalogItem),
                                invocation.getArgument(1),
                                1
                        )
                ));

        when(cartItemRepository.findAllByUserIdAndItemIdIn(
                firstUserId, List.of(itemId)))
                .thenReturn(Flux.just(firstCartItem));

        when(cartItemRepository.findAllByUserIdAndItemIdIn(
                secondUserId, List.of(itemId)))
                .thenReturn(Flux.just(secondCartItem));

        // Первый пользователь заполняет общий кеш каталога.
        StepVerifier.create(itemService.findItems(
                        "", ItemSort.NO, 1, 10,
                        Optional.of(firstUserId)))
                .assertNext(page -> {
                    assertThat(page.getContent()).hasSize(1);
                    assertThat(page.getContent().getFirst().count())
                            .isEqualTo(2);
                })
                .verifyComplete();

        // Второй пользователь получает тот же каталог,
        // но количество из собственной корзины.
        StepVerifier.create(itemService.findItems(
                        "", ItemSort.NO, 1, 10,
                        Optional.of(secondUserId)))
                .assertNext(page ->
                        assertThat(page.getContent().getFirst().count())
                                .isEqualTo(1))
                .verifyComplete();

        // Анонимный пользователь не получает чужие количества.
        StepVerifier.create(itemService.findItems(
                        "", ItemSort.NO, 1, 10,
                        Optional.empty()))
                .assertNext(page ->
                        assertThat(page.getContent().getFirst().count())
                                .isZero())
                .verifyComplete();

        // Изменение корзины не требует инвалидирования каталога.
        firstCartItem.increment();

        StepVerifier.create(itemService.findItems(
                        "", ItemSort.NO, 1, 10,
                        Optional.of(firstUserId)))
                .assertNext(page ->
                        assertThat(page.getContent().getFirst().count())
                                .isEqualTo(3))
                .verifyComplete();

        // Каталог загружен из репозитория только один раз.
        verify(itemRepository, times(1))
                .findItems(eq(""), any(Pageable.class));

        verify(cartItemRepository, times(2))
                .findAllByUserIdAndItemIdIn(
                        firstUserId, List.of(itemId));

        verify(cartItemRepository, times(1))
                .findAllByUserIdAndItemIdIn(
                        secondUserId, List.of(itemId));

        verifyNoMoreInteractions(cartItemRepository);
    }

    @Test
    void cachedItem_shouldKeepCartCountsIsolatedBetweenUsers() {
        var cacheService = createCacheService(
                "mymarket:test:" + UUID.randomUUID());

        var itemRepository = mock(ItemRepository.class);
        var cartItemRepository = mock(CartItemRepository.class);

        var itemService = new ItemServiceImpl(
                itemRepository,
                cartItemRepository,
                mock(ImageValidationService.class),
                cacheService,
                DataSize.ofMegabytes(5)
        );

        Long firstUserId = 1L;
        Long secondUserId = 2L;
        Long itemId = 1L;

        var item = testData.createItem(itemId);

        var firstCartItem = new CartItem(firstUserId, itemId);
        firstCartItem.increment();

        var secondCartItem = new CartItem(secondUserId, itemId);

        when(itemRepository.findById(itemId))
                .thenReturn(Mono.just(item));

        when(cartItemRepository.findByUserIdAndItemId(
                firstUserId, itemId))
                .thenReturn(Mono.just(firstCartItem));

        when(cartItemRepository.findByUserIdAndItemId(
                secondUserId, itemId))
                .thenReturn(Mono.just(secondCartItem));

        StepVerifier.create(itemService.findItemDtoById(
                        itemId, Optional.of(firstUserId)))
                .assertNext(dto ->
                        assertThat(dto.count()).isEqualTo(2))
                .verifyComplete();

        StepVerifier.create(itemService.findItemDtoById(
                        itemId, Optional.of(secondUserId)))
                .assertNext(dto ->
                        assertThat(dto.count()).isEqualTo(1))
                .verifyComplete();

        StepVerifier.create(itemService.findItemDtoById(
                        itemId, Optional.empty()))
                .assertNext(dto ->
                        assertThat(dto.count()).isZero())
                .verifyComplete();

        firstCartItem.increment();

        StepVerifier.create(itemService.findItemDtoById(
                        itemId, Optional.of(firstUserId)))
                .assertNext(dto ->
                        assertThat(dto.count()).isEqualTo(3))
                .verifyComplete();

        verify(itemRepository, times(1)).findById(itemId);

        verify(cartItemRepository, times(2))
                .findByUserIdAndItemId(firstUserId, itemId);

        verify(cartItemRepository, times(1))
                .findByUserIdAndItemId(secondUserId, itemId);

        verifyNoMoreInteractions(cartItemRepository);
    }

    private ItemCacheService createCacheService(String namespace) {
        return new ItemCacheService(
                redisTemplate,
                new ObjectMapper(),
                true,
                namespace
        );
    }
}
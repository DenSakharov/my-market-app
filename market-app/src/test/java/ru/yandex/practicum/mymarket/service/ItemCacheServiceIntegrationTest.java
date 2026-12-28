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

    private ItemCacheService createCacheService(String namespace) {
        return new ItemCacheService(
                redisTemplate,
                new ObjectMapper(),
                true,
                namespace
        );
    }
}
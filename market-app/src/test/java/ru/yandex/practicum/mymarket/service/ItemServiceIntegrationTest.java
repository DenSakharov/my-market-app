package ru.yandex.practicum.mymarket.service;

import io.r2dbc.spi.R2dbcException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class ItemServiceIntegrationTest {

    private final TestDataFactory testData = new TestDataFactory();

    @Autowired
    private ItemService itemService;

    @Autowired
    private ItemRepository itemRepository;

    private Long itemId;
    private String createdTitle;

    @AfterEach
    void tearDown() {
        if (itemId != null) {
            itemRepository.deleteById(itemId).block();
        }

        if (createdTitle != null) {
            itemRepository.findItems(
                            createdTitle,
                            PageRequest.of(0, 10))
                    .flatMapMany(page ->
                            Flux.fromIterable(page.getContent()))
                    .filter(item -> createdTitle.equals(item.title()))
                    .concatMap(item -> itemRepository.deleteById(item.id()))
                    .then()
                    .block();
        }
    }

    @Test
    void createItem_shouldPersistItemAndImage() {
        // Arrange
        CreateItemRequest request = testData.createRequest();
        createdTitle = uniqueTitle();
        byte[] imageBytes = testData.imageBytes();

        request.setTitle(createdTitle);
        request.setImage(testData.createImage(imageBytes));

        // Act
        StepVerifier.create(itemService.createItem(request))
                .verifyComplete();

        // Assert
        // Assert
        StepVerifier.create(itemRepository.findItems(
                        createdTitle,
                        PageRequest.of(0, 10)))
                .assertNext(result -> {
                    assertThat(result.getContent()).hasSize(1);

                    var catalogItem = result.getContent().getFirst();

                    assertThat(catalogItem.title())
                            .isEqualTo(createdTitle);

                    assertThat(catalogItem.description())
                            .isEqualTo(request.getDescription());

                    assertThat(catalogItem.price())
                            .isEqualTo(request.getPrice());

                    itemId = catalogItem.id();
                })
                .verifyComplete();

        StepVerifier.create(itemRepository.findById(itemId))
                .assertNext(savedItem -> {
                    assertThat(savedItem.getImage())
                            .containsExactly(imageBytes);

                    assertThat(savedItem.getImageContentType())
                            .isEqualTo(TestDataFactory.IMAGE_CONTENT_TYPE);
                })
                .verifyComplete();
    }

    @Test
    void findById_shouldReturnPersistedItem() {
        // Arrange
        Item persistedItem = itemRepository
                .save(testData.createItem())
                .block();

        itemId = persistedItem.getId();

        // Act & Assert
        StepVerifier.create(itemService.findById(itemId))
                .assertNext(foundItem -> {
                    assertThat(foundItem.getId())
                            .isEqualTo(persistedItem.getId());

                    assertThat(foundItem.getTitle())
                            .isEqualTo(persistedItem.getTitle());

                    assertThat(foundItem.getDescription())
                            .isEqualTo(persistedItem.getDescription());

                    assertThat(foundItem.getPrice())
                            .isEqualTo(persistedItem.getPrice());

                    assertThat(foundItem.getImage())
                            .containsExactly(testData.imageBytes());

                    assertThat(foundItem.getImageContentType())
                            .isEqualTo(TestDataFactory.IMAGE_CONTENT_TYPE);
                })
                .verifyComplete();
    }

    @Test
    void findById_shouldThrowNotFoundWhenItemDoesNotExist() {
        // Arrange
        long missingId = Long.MAX_VALUE;

        StepVerifier.create(itemRepository.findById(missingId))
                .verifyComplete();

        // Act & Assert
        StepVerifier.create(itemService.findById(missingId))
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception ->
                                                assertThat(exception.getStatusCode())
                                                        .isEqualTo(HttpStatus.NOT_FOUND)
                                ))
                .verify();
    }

    @Test
    void createItem_shouldNotPersistItemWhenImageIsEmpty() {
        // Arrange
        CreateItemRequest request = testData.createRequest();
        createdTitle = uniqueTitle();

        request.setTitle(createdTitle);
        request.setImage(testData.createImage(new byte[0]));

        // Act & Assert
        StepVerifier.create(itemService.createItem(request))
                .expectError(IllegalArgumentException.class)
                .verify();

        StepVerifier.create(itemRepository.findItems(
                        createdTitle,
                        PageRequest.of(0, 10)))
                .assertNext(result ->
                        assertThat(result.getContent()).isEmpty())
                .verifyComplete();
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -100L})
    void saveItem_shouldRejectNonPositivePrice(long price) {
        // Arrange
        createdTitle = uniqueTitle();

        Item item = new Item(
                createdTitle,
                "Описание товара",
                null,
                null,
                price
        );

        // Act & Assert
        StepVerifier.create(itemRepository.save(item))
                .expectErrorSatisfies(error -> {
                    assertThat(error)
                            .isInstanceOf(DataIntegrityViolationException.class);

                    assertThat(error.getCause())
                            .isInstanceOfSatisfying(
                                    R2dbcException.class,
                                    exception -> {
                                        assertThat(exception.getSqlState())
                                                .isEqualTo("23514");

                                        assertThat(exception.getMessage())
                                                .contains("chk_items_price_positive");
                                    }
                            );
                })
                .verify();

        StepVerifier.create(itemRepository.findItems(
                        createdTitle,
                        PageRequest.of(0, 10)))
                .assertNext(result ->
                        assertThat(result.getContent()).isEmpty())
                .verifyComplete();
    }

    private String uniqueTitle() {
        return "service-test-" + UUID.randomUUID();
    }
}
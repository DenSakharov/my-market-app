package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.testdata.ItemTestDataFactory;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
@Transactional
class ItemServiceIntegrationTest {

    private final ItemTestDataFactory testData = new ItemTestDataFactory();

    @Autowired
    private ItemService itemService;

    @Autowired
    private ItemRepository itemRepository;

    @Test
    void createItem_shouldPersistItemAndImage() {
        CreateItemRequest request = testData.createRequest();
        String title = uniqueTitle();
        byte[] imageBytes = testData.imageBytes();

        request.setTitle(title);
        request.setImage(testData.createImage(imageBytes));

        itemService.createItem(request);

        Page<Item> result = itemRepository.search(title, PageRequest.of(0, 10));

        assertThat(result.getContent()).hasSize(1);

        Item savedItem = result.getContent().get(0);
        assertThat(savedItem.getTitle()).isEqualTo(title);
        assertThat(savedItem.getDescription()).isEqualTo(request.getDescription());
        assertThat(savedItem.getPrice()).isEqualTo(request.getPrice());
        assertThat(savedItem.getImage()).containsExactly(imageBytes);
        assertThat(savedItem.getImageContentType())
                .isEqualTo(ItemTestDataFactory.IMAGE_CONTENT_TYPE);
    }

    @Test
    void findById_shouldReturnPersistedItem() {
        Item persistedItem = itemRepository.save(testData.createItem());

        Item foundItem = itemService.findById(persistedItem.getId());

        assertThat(foundItem.getId()).isEqualTo(persistedItem.getId());
        assertThat(foundItem.getTitle()).isEqualTo(persistedItem.getTitle());
        assertThat(foundItem.getDescription()).isEqualTo(persistedItem.getDescription());
        assertThat(foundItem.getPrice()).isEqualTo(persistedItem.getPrice());
        assertThat(foundItem.getImage()).containsExactly(testData.imageBytes());
        assertThat(foundItem.getImageContentType())
                .isEqualTo(ItemTestDataFactory.IMAGE_CONTENT_TYPE);
    }

    @Test
    void findById_shouldThrowNotFoundWhenItemDoesNotExist() {
        long missingId = Long.MAX_VALUE;
        assertThat(itemRepository.findById(missingId)).isEmpty();

        assertThatThrownBy(() -> itemService.findById(missingId))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.NOT_FOUND)
                );
    }

    @Test
    void createItem_shouldNotPersistItemWhenImageIsEmpty() {
        CreateItemRequest request = testData.createRequest();
        String title = uniqueTitle();

        request.setTitle(title);
        request.setImage(testData.createImage(new byte[0]));

        assertThatThrownBy(() -> itemService.createItem(request))
                .isInstanceOf(IllegalArgumentException.class);

        Page<Item> result = itemRepository.search(title, PageRequest.of(0, 10));
        assertThat(result.getContent()).isEmpty();
    }

    private String uniqueTitle() {
        return "service-test-" + UUID.randomUUID();
    }
}
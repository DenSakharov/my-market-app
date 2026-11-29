package ru.yandex.practicum.mymarket.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.testdata.ItemTestDataFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class ItemRepositoryTest {

    private static final int PAGE_SIZE = 2;

    private final ItemTestDataFactory testData = new ItemTestDataFactory();

    @Autowired
    private ItemRepository itemRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void saveAndFindById_shouldPersistAllItemFields() {
        byte[] imageBytes = {10, 20, 30, 40};
        Item item = createItem(
                "Test Item Title",
                "Test Item Description",
                imageBytes,
                ItemTestDataFactory.IMAGE_CONTENT_TYPE,
                12_345L
        );

        Item savedItem = itemRepository.saveAndFlush(item);
        entityManager.clear();

        Item loadedItem = itemRepository.findById(savedItem.getId()).orElseThrow();

        assertThat(loadedItem.getId()).isEqualTo(savedItem.getId());
        assertThat(loadedItem.getTitle()).isEqualTo("Test Item Title");
        assertThat(loadedItem.getDescription()).isEqualTo("Test Item Description");
        assertThat(loadedItem.getPrice()).isEqualTo(12_345L);
        assertThat(loadedItem.getImage()).containsExactly(imageBytes);
        assertThat(loadedItem.getImageContentType())
                .isEqualTo(ItemTestDataFactory.IMAGE_CONTENT_TYPE);
    }

    @Test
    void search_shouldFindItemByTitle() {
        itemRepository.saveAndFlush(createItem(
                "Test Item Title",
                "Test Item Description",
                12_345L
        ));

        Page<Item> result = itemRepository.search(
                "Test",
                PageRequest.of(0, 10)
        );

        assertThat(result.getContent())
                .extracting(Item::getTitle)
                .containsExactly("Test Item Title");
    }

    @Test
    void search_shouldFindItemByDescription() {
        itemRepository.saveAndFlush(createItem(
                "Test Item Title",
                "Test Item Description",
                12_345L
        ));

        Page<Item> result = itemRepository.search(
                "Description",
                PageRequest.of(0, 10)
        );

        assertThat(result.getContent())
                .extracting(Item::getTitle)
                .containsExactly("Test Item Title");
    }

    @Test
    void search_shouldReturnEmptyPageWhenNothingMatches() {
        itemRepository.saveAndFlush(createItem(
                "Test Item Title",
                "Test Item Description",
                12_345L
        ));

        Page<Item> result = itemRepository.search(
                "camera",
                PageRequest.of(0, 10)
        );

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }

    @Test
    void search_shouldApplyPriceSortingAndPagination() {
        itemRepository.saveAll(List.of(
                createItem("search item A", "common search phrase", 300L),
                createItem("search item B", "common search phrase", 100L),
                createItem("search item C", "common search phrase", 200L)
        ));
        itemRepository.flush();

        PageRequest firstPageRequest = PageRequest.of(
                0,
                PAGE_SIZE,
                Sort.by("price").ascending()
        );

        Page<Item> firstPage = itemRepository.search(
                "common search phrase",
                firstPageRequest
        );
        Page<Item> secondPage = itemRepository.search(
                "common search phrase",
                firstPageRequest.next()
        );

        assertThat(firstPage.getContent())
                .extracting(Item::getTitle)
                .containsExactly("search item B", "search item C");
        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.hasNext()).isTrue();

        assertThat(secondPage.getContent())
                .extracting(Item::getTitle)
                .containsExactly("search item A");
        assertThat(secondPage.hasPrevious()).isTrue();
    }

    @Test
    void search_shouldApplyTitleSorting() {
        itemRepository.saveAll(List.of(
                createItem("search item C", "common search phrase", 100L),
                createItem("search item A", "common search phrase", 300L),
                createItem("search item B", "common search phrase", 200L)
        ));
        itemRepository.flush();

        Page<Item> result = itemRepository.search(
                "common search phrase",
                PageRequest.of(0, 10, Sort.by("title").ascending())
        );

        assertThat(result.getContent())
                .extracting(Item::getTitle)
                .containsExactly(
                        "search item A",
                        "search item B",
                        "search item C"
                );
    }

    private Item createItem(String title, String description, long price) {
        return createItem(
                title,
                description,
                testData.imageBytes(),
                ItemTestDataFactory.IMAGE_CONTENT_TYPE,
                price
        );
    }

    private Item createItem(
            String title,
            String description,
            byte[] image,
            String contentType,
            long price
    ) {
        return testData.createItem(title, description, image, contentType, price);
    }
}
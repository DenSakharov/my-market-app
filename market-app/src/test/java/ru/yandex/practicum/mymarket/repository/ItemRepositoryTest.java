package ru.yandex.practicum.mymarket.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.r2dbc.DataR2dbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ru.yandex.practicum.mymarket.dto.CatalogItem;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataR2dbcTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class ItemRepositoryTest {

    private static final int PAGE_SIZE = 2;

    private final TestDataFactory testData = new TestDataFactory();

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private OrderItemRepository orderItemRepository;

    @Autowired
    private OrderRepository orderRepository;

    @BeforeEach
    void setUp() {
        orderItemRepository.deleteAll()
                .then(orderRepository.deleteAll())
                .then(cartItemRepository.deleteAll())
                .then(itemRepository.deleteAll())
                .block();
    }

    @Test
    void saveAndFindById_shouldPersistAllItemFields() {
        byte[] imageBytes = {10, 20, 30, 40};

        Item item = createItem(
                "Test Item Title",
                "Test Item Description",
                imageBytes,
                TestDataFactory.IMAGE_CONTENT_TYPE,
                12_345L
        );

        Item savedItem = itemRepository.save(item).block();

        StepVerifier.create(
                        itemRepository.findById(savedItem.getId()))
                .assertNext(loadedItem -> {
                    assertThat(loadedItem.getId())
                            .isEqualTo(savedItem.getId());

                    assertThat(loadedItem.getTitle())
                            .isEqualTo("Test Item Title");

                    assertThat(loadedItem.getDescription())
                            .isEqualTo("Test Item Description");

                    assertThat(loadedItem.getPrice())
                            .isEqualTo(12_345L);

                    assertThat(loadedItem.getImage())
                            .containsExactly(imageBytes);

                    assertThat(loadedItem.getImageContentType())
                            .isEqualTo(TestDataFactory.IMAGE_CONTENT_TYPE);
                })
                .verifyComplete();
    }

    @Test
    void search_shouldFindItemByTitle() {
        itemRepository.save(createItem(
                "Test Item Title",
                "Test Item Description",
                12_345L
        )).block();

        StepVerifier.create(itemRepository.findItems(
                        "Title",
                        PageRequest.of(0, 10)))
                .assertNext(result ->
                        assertThat(result.getContent())
                                .extracting(CatalogItem::title)
                                .containsExactly("Test Item Title"))
                .verifyComplete();
    }

    @Test
    void search_shouldFindItemByDescription() {
        itemRepository.save(createItem(
                "Test Item Title",
                "Test Item Description",
                12_345L
        )).block();

        StepVerifier.create(itemRepository.findItems(
                        "Description",
                        PageRequest.of(0, 10)))
                .assertNext(result ->
                        assertThat(result.getContent())
                                .extracting(CatalogItem::title)
                                .containsExactly("Test Item Title"))
                .verifyComplete();
    }

    @Test
    void search_shouldReturnEmptyPageWhenNothingMatches() {
        itemRepository.save(createItem(
                "Test Item Title",
                "Test Item Description",
                12_345L
        )).block();

        StepVerifier.create(itemRepository.findItems(
                        "camera",
                        PageRequest.of(0, 10)))
                .assertNext(result -> {
                    assertThat(result.getContent()).isEmpty();
                    assertThat(result.getTotalElements()).isZero();
                })
                .verifyComplete();
    }

    @Test
    void search_shouldApplyPriceSortingAndPagination() {
        itemRepository.saveAll(List.of(
                createItem("search item A", "common search phrase", 300L),
                createItem("search item B", "common search phrase", 100L),
                createItem("search item C", "common search phrase", 200L)
        )).then().block();

        PageRequest firstPageRequest = PageRequest.of(
                0,
                PAGE_SIZE,
                Sort.by("price").ascending()
        );

        StepVerifier.create(itemRepository.findItems(
                        "common search phrase",
                        firstPageRequest))
                .assertNext(firstPage -> {
                    assertThat(firstPage.getContent())
                            .extracting(CatalogItem::title)
                            .containsExactly(
                                    "search item B",
                                    "search item C"
                            );

                    assertThat(firstPage.getTotalElements())
                            .isEqualTo(3);

                    assertThat(firstPage.hasNext()).isTrue();
                })
                .verifyComplete();

        StepVerifier.create(itemRepository.findItems(
                        "common search phrase",
                        firstPageRequest.next()))
                .assertNext(secondPage -> {
                    assertThat(secondPage.getContent())
                            .extracting(CatalogItem::title)
                            .containsExactly("search item A");

                    assertThat(secondPage.hasPrevious()).isTrue();
                })
                .verifyComplete();
    }

    @Test
    void search_shouldApplyTitleSorting() {
        itemRepository.saveAll(List.of(
                createItem("search item C", "common search phrase", 100L),
                createItem("search item A", "common search phrase", 300L),
                createItem("search item B", "common search phrase", 200L)
        )).then().block();

        StepVerifier.create(itemRepository.findItems(
                        "common search phrase",
                        PageRequest.of(
                                0, 10,
                                Sort.by("title").ascending()
                        )))
                .assertNext(result ->
                        assertThat(result.getContent())
                                .extracting(CatalogItem::title)
                                .containsExactly(
                                        "search item A",
                                        "search item B",
                                        "search item C"
                                ))
                .verifyComplete();
    }

    @ParameterizedTest
    @ValueSource(strings = {"%", "_", "!"})
    void search_shouldTreatSpecialCharactersInTitleAsLiterals(
            String character) {

        String expectedTitle = "Product" + character + "Name";

        itemRepository.saveAll(List.of(
                createItem(expectedTitle, "Description", 100L),
                createItem("ProductXName", "Description", 200L),
                createItem("ProductName", "Description", 300L)
        )).then().block();

        StepVerifier.create(itemRepository.findItems(
                        "Product" + character + "Name",
                        PageRequest.of(0, 10)))
                .assertNext(result -> {
                    assertThat(result.getContent())
                            .extracting(CatalogItem::title)
                            .containsExactly(expectedTitle);

                    assertThat(result.getTotalElements()).isEqualTo(1);
                })
                .verifyComplete();
    }

    @ParameterizedTest
    @ValueSource(strings = {"%", "_", "!"})
    void search_shouldTreatSpecialCharactersInDescriptionAsLiterals(
            String character) {

        itemRepository.saveAll(List.of(
                createItem(
                        "Matching item",
                        "Value" + character + "Test",
                        100L
                ),
                createItem(
                        "Another item",
                        "ValueXTest",
                        200L
                ),
                createItem(
                        "Third item",
                        "ValueTest",
                        300L
                )
        )).then().block();

        StepVerifier.create(itemRepository.findItems(
                        "Value" + character + "Test",
                        PageRequest.of(0, 10)))
                .assertNext(result -> {
                    assertThat(result.getContent())
                            .extracting(CatalogItem::title)
                            .containsExactly("Matching item");

                    assertThat(result.getTotalElements()).isEqualTo(1);
                })
                .verifyComplete();
    }

    private Item createItem(
            String title,
            String description,
            long price
    ) {
        return createItem(
                title,
                description,
                testData.imageBytes(),
                TestDataFactory.IMAGE_CONTENT_TYPE,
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
        return testData.createItem(
                title, description, image, contentType, price
        );
    }
}
package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.databind.ObjectMapper;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;
import org.springframework.data.domain.PageImpl;
import ru.yandex.practicum.mymarket.dto.CatalogItem;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.model.CartItem;

import java.util.List;
import java.util.Optional;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ItemServiceImplTest {

    private static final Long USER_ID = TestDataFactory.USER_ID;
    private static final long ITEM_ID = 1L;

    private final TestDataFactory testData = new TestDataFactory();

    @Mock
    private ItemRepository itemRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ImageValidationService imageValidationService;

    private ItemServiceImpl itemService;

    @BeforeEach
    void setUp() {
        ItemCacheService itemCacheService = new ItemCacheService(
                mock(ReactiveStringRedisTemplate.class),
                new ObjectMapper(),
                false,
                "mymarket:test"
        );

        itemService = new ItemServiceImpl(
                itemRepository,
                cartItemRepository,
                imageValidationService,
                itemCacheService,
                DataSize.ofMegabytes(5)
        );
    }

    @Test
    void createItem_shouldTrimTextAndSaveImageMetadata() {
        // Arrange
        CreateItemRequest request = testData.createRequest();

        String title = request.getTitle();
        String description = request.getDescription();
        long price = request.getPrice();
        byte[] imageBytes = testData.imageBytes();

        request.setTitle("  " + title + "  ");
        request.setDescription("  " + description + "  ");
        request.setImage(testData.createImage(imageBytes));

        when(imageValidationService.validateImage(any(byte[].class)))
                .thenReturn(TestDataFactory.IMAGE_CONTENT_TYPE);

        when(itemRepository.save(any(Item.class)))
                .thenAnswer(invocation ->
                        Mono.just(invocation.<Item>getArgument(0)));

        // Act
        StepVerifier.create(itemService.createItem(request))
                .verifyComplete();

        // Assert
        ArgumentCaptor<Item> itemCaptor =
                ArgumentCaptor.forClass(Item.class);

        verify(itemRepository).save(itemCaptor.capture());

        Item savedItem = itemCaptor.getValue();

        assertThat(savedItem.getTitle()).isEqualTo(title);
        assertThat(savedItem.getDescription()).isEqualTo(description);
        assertThat(savedItem.getImage()).containsExactly(imageBytes);

        assertThat(savedItem.getImageContentType())
                .isEqualTo(TestDataFactory.IMAGE_CONTENT_TYPE);

        assertThat(savedItem.getPrice()).isEqualTo(price);

        verify(imageValidationService).validateImage(aryEq(imageBytes));
    }

    @Test
    void createItem_shouldRejectMissingImage() {
        // Arrange
        CreateItemRequest request = testData.createRequest();

        // Act & Assert
        StepVerifier.create(
                        Mono.defer(() -> itemService.createItem(request)))
                .expectError(IllegalArgumentException.class)
                .verify();

        verifyNoInteractions(itemRepository);
    }

    @Test
    void createItem_shouldRejectEmptyImage() {
        // Arrange
        CreateItemRequest request = testData.createRequest();
        request.setImage(testData.createImage(new byte[0]));

        when(imageValidationService.validateImage(any(byte[].class)))
                .thenThrow(IllegalArgumentException.class);

        // Act & Assert
        StepVerifier.create(itemService.createItem(request))
                .expectError(IllegalArgumentException.class)
                .verify();

        verifyNoInteractions(itemRepository);
    }

    @Test
    void createItem_shouldPropagateErrorWhenReadingImage() {
        // Arrange
        CreateItemRequest request = testData.createRequest();

        FilePart image = mock(FilePart.class);

        IOException ioException = new IOException("Ошибка чтения");

        when(image.content())
                .thenReturn(Flux.error(ioException));

        request.setImage(image);

        // Act & Assert
        StepVerifier.create(itemService.createItem(request))
                .expectErrorSatisfies(error ->
                        assertThat(error).isSameAs(ioException))
                .verify();

        verifyNoInteractions(
                itemRepository,
                imageValidationService
        );
    }

    @Test
    void findById_shouldReturnItemWhenItExists() {
        // Arrange
        Item item = testData.createItem(ITEM_ID);

        when(itemRepository.findById(ITEM_ID))
                .thenReturn(Mono.just(item));

        // Act & Assert
        StepVerifier.create(itemService.findById(ITEM_ID))
                .assertNext(result ->
                        assertThat(result).isSameAs(item))
                .verifyComplete();

        verify(itemRepository).findById(ITEM_ID);
    }

    @Test
    void findById_shouldThrowNotFoundWhenItemDoesNotExist() {
        // Arrange
        when(itemRepository.findById(ITEM_ID))
                .thenReturn(Mono.empty());

        // Act & Assert
        StepVerifier.create(itemService.findById(ITEM_ID))
                .expectErrorSatisfies(error ->
                        assertThat(error)
                                .isInstanceOfSatisfying(
                                        ResponseStatusException.class,
                                        exception ->
                                                assertThat(exception.getStatusCode())
                                                        .isEqualTo(HttpStatus.NOT_FOUND)
                                ))
                .verify();

        verify(itemRepository).findById(ITEM_ID);
    }

    @ParameterizedTest
    @EnumSource(ItemSort.class)
    void findItems_shouldApplyPaginationAndRequestedSort(ItemSort itemSort) {
        // Arrange
        String search = "товар";
        int pageNumber = 2;
        int pageSize = 5;

        when(itemRepository.findItems(eq(search), any(Pageable.class)))
                .thenAnswer(invocation ->
                        Mono.just(Page.<CatalogItem>empty(
                                invocation.getArgument(1)
                        )));

        // Act
        StepVerifier.create(
                        itemService.findItems(
                                search,
                                itemSort,
                                pageNumber,
                                pageSize,
                                Optional.of(USER_ID)
                        ))
                .assertNext(result -> {
                    assertThat(result.getContent()).isEmpty();
                    assertThat(result.getTotalElements()).isZero();
                })
                .verifyComplete();

        // Assert
        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);

        verify(itemRepository)
                .findItems(eq(search), pageableCaptor.capture());

        Pageable pageable = pageableCaptor.getValue();

        assertThat(pageable.getPageNumber())
                .isEqualTo(pageNumber - 1);

        assertThat(pageable.getPageSize())
                .isEqualTo(pageSize);

        Sort expectedSort = switch (itemSort) {
            case ALPHA -> Sort.by("title").ascending();
            case PRICE -> Sort.by("price").ascending();
            case NO -> Sort.unsorted();
        };

        assertThat(pageable.getSort()).isEqualTo(expectedSort);

        verifyNoInteractions(cartItemRepository);
    }

    @Test
    void findItems_shouldLoadCartCountsInSingleBatch() {
        // Arrange
        CatalogItem firstItem = new CatalogItem(
                1L, "Первый товар", "Описание", 100L
        );

        CatalogItem secondItem = new CatalogItem(
                2L, "Второй товар", "Описание", 200L
        );

        CatalogItem thirdItem = new CatalogItem(
                3L, "Третий товар", "Описание", 300L
        );

        List<Long> itemIds = List.of(1L, 2L, 3L);

        CartItem firstCartItem = new CartItem(USER_ID, 1L);
        firstCartItem.increment();

        CartItem thirdCartItem = new CartItem(USER_ID, 3L);

        when(itemRepository.findItems(eq(""), any(Pageable.class)))
                .thenAnswer(invocation -> Mono.just(
                        new PageImpl<>(
                                List.of(firstItem, secondItem, thirdItem),
                                invocation.getArgument(1),
                                3
                        )
                ));

        when(cartItemRepository.findAllByUserIdAndItemIdIn(USER_ID, itemIds))
                .thenReturn(Flux.just(firstCartItem, thirdCartItem));

        // Act & Assert
        StepVerifier.create(
                        itemService.findItems("", ItemSort.NO, 1, 10, Optional.of(USER_ID)))
                .assertNext(result -> {
                    assertThat(result.getTotalElements()).isEqualTo(3);

                    assertThat(result.getContent())
                            .extracting(ItemDto::id)
                            .containsExactly(1L, 2L, 3L);

                    assertThat(result.getContent())
                            .extracting(ItemDto::count)
                            .containsExactly(2, 0, 1);
                })
                .verifyComplete();

        verify(cartItemRepository).findAllByUserIdAndItemIdIn(USER_ID, itemIds);

        verify(cartItemRepository, never())
                .findByUserIdAndItemId(anyLong(), anyLong());

        verifyNoMoreInteractions(cartItemRepository);
    }

    @Test
    void findItems_shouldReturnZeroCountsForAnonymousUser() {
        CatalogItem item = new CatalogItem(
                ITEM_ID, "Товар", "Описание", 100L
        );

        when(itemRepository.findItems(eq(""), any(Pageable.class)))
                .thenAnswer(invocation -> Mono.just(
                        new PageImpl<>(
                                List.of(item),
                                invocation.getArgument(1),
                                1
                        )
                ));

        StepVerifier.create(
                        itemService.findItems(
                                "", ItemSort.NO, 1, 10,
                                Optional.empty()
                        ))
                .assertNext(result -> {
                    assertThat(result.getContent()).hasSize(1);
                    assertThat(result.getContent().getFirst().count())
                            .isZero();
                })
                .verifyComplete();

        verifyNoInteractions(cartItemRepository);
    }
}

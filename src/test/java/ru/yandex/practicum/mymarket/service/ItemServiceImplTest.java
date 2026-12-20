package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.dto.CreateItemRequest;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.repository.ItemRepository;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import java.io.IOException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItemServiceImplTest {

    private static final long ITEM_ID = 1L;

    private final TestDataFactory testData = new TestDataFactory();

    @Mock
    private ItemRepository itemRepository;

    @InjectMocks
    private ItemServiceImpl itemService;

    @Mock
    private ImageValidationService imageValidationService;

    @Test
    void createItem_shouldTrimTextAndSaveImageMetadata() {
        CreateItemRequest request = testData.createRequest();

        String title = request.getTitle();
        String description = request.getDescription();
        long price = request.getPrice();
        byte[] imageBytes = testData.imageBytes();

        request.setTitle("  " + title + "  ");
        request.setDescription("  " + description + "  ");
        request.setImage(testData.createImage(imageBytes));

        when(imageValidationService.validateImage(request.getImage()))
                .thenReturn(TestDataFactory.IMAGE_CONTENT_TYPE);

        itemService.createItem(request);

        ArgumentCaptor<Item> itemCaptor = ArgumentCaptor.forClass(Item.class);
        verify(itemRepository).save(itemCaptor.capture());

        Item savedItem = itemCaptor.getValue();

        assertThat(savedItem.getTitle()).isEqualTo(title);
        assertThat(savedItem.getDescription()).isEqualTo(description);
        assertThat(savedItem.getImage()).containsExactly(imageBytes);
        assertThat(savedItem.getImageContentType())
                .isEqualTo(TestDataFactory.IMAGE_CONTENT_TYPE);
        assertThat(savedItem.getPrice()).isEqualTo(price);
    }

    @Test
    void createItem_shouldRejectMissingImage() {
        CreateItemRequest request = testData.createRequest();

        when(imageValidationService.validateImage(null))
                .thenThrow(IllegalArgumentException.class);

        assertThatThrownBy(() -> itemService.createItem(request))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(itemRepository);
    }

    @Test
    void createItem_shouldRejectEmptyImage() {
        CreateItemRequest request = testData.createRequest();
        request.setImage(testData.createImage(new byte[0]));

        when(imageValidationService.validateImage(request.getImage()))
                .thenThrow(IllegalArgumentException.class);

        assertThatThrownBy(() -> itemService.createItem(request))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(itemRepository);
    }

    @Test
    void createItem_shouldWrapIOExceptionWhenReadingImage() throws IOException {
        CreateItemRequest request = testData.createRequest();
        MultipartFile image = mock(MultipartFile.class);
        IOException ioException = new IOException("Ошибка чтения");

        when(imageValidationService.validateImage(image))
                .thenReturn("image/png");

        when(image.getBytes()).thenThrow(ioException);

        request.setImage(image);

        assertThatThrownBy(() -> itemService.createItem(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Не удалось прочитать изображение")
                .hasCause(ioException);

        verifyNoInteractions(itemRepository);
    }

    @Test
    void findById_shouldReturnItemWhenItExists() {
        Item item = testData.createItem();

        when(itemRepository.findById(ITEM_ID))
                .thenReturn(Optional.of(item));

        assertThat(itemService.findById(ITEM_ID)).isSameAs(item);

        verify(itemRepository).findById(ITEM_ID);
    }

    @Test
    void findById_shouldThrowNotFoundWhenItemDoesNotExist() {
        when(itemRepository.findById(ITEM_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> itemService.findById(ITEM_ID))
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode())
                                .isEqualTo(HttpStatus.NOT_FOUND)
                );

        verify(itemRepository).findById(ITEM_ID);
    }

    @ParameterizedTest
    @EnumSource(ItemSort.class)
    void findItems_shouldApplyPaginationAndRequestedSort(ItemSort itemSort) {
        String search = "товар";
        int pageNumber = 2;
        int pageSize = 5;

        when(itemRepository.search(eq(search), any(Pageable.class)))
                .thenReturn(Page.empty());

        itemService.findItems(search, itemSort, pageNumber, pageSize);

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);

        verify(itemRepository).search(eq(search), pageableCaptor.capture());

        Pageable pageable = pageableCaptor.getValue();

        assertThat(pageable.getPageNumber()).isEqualTo(pageNumber - 1);
        assertThat(pageable.getPageSize()).isEqualTo(pageSize);

        Sort expectedSort = switch (itemSort) {
            case ALPHA -> Sort.by("title").ascending();
            case PRICE -> Sort.by("price").ascending();
            case NO -> Sort.unsorted();
        };

        assertThat(pageable.getSort()).isEqualTo(expectedSort);
    }
}
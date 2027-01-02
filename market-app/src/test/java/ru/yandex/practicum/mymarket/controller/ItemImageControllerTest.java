package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import ru.yandex.practicum.mymarket.config.SecurityConfig;
import ru.yandex.practicum.mymarket.repository.UserRepository;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.CurrentUserService;
import ru.yandex.practicum.mymarket.service.ItemService;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import static org.mockito.Mockito.*;

@WebFluxTest(ItemsController.class)
@Import(SecurityConfig.class)
class ItemImageControllerTest {

    private static final long PNG_ITEM_ID = 1L;
    private static final long JPEG_ITEM_ID = 2L;
    private static final long NULL_IMAGE_ITEM_ID = 3L;
    private static final long EMPTY_IMAGE_ITEM_ID = 4L;
    private static final long NULL_CONTENT_TYPE_ITEM_ID = 5L;
    private static final long MISSING_ITEM_ID = 404L;

    private static final String PNG_CONTENT_TYPE = "image/png";
    private static final String JPEG_CONTENT_TYPE = "image/jpeg";

    private final TestDataFactory testData = new TestDataFactory();

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private ItemService itemService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CartService cartService;

    @MockitoBean
    private CurrentUserService currentUserService;

    @Test
    void getItemImage_shouldReturnPngBytesAndContentType() {
        byte[] imageBytes = {1, 2, 3, 4};

        when(itemService.findById(PNG_ITEM_ID))
                .thenReturn(Mono.just(
                        testData.createItem(imageBytes, PNG_CONTENT_TYPE)
                ));

        webTestClient.get()
                .uri("/items/{id}/image", PNG_ITEM_ID)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.IMAGE_PNG)
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectBody(byte[].class).isEqualTo(imageBytes);

        verify(itemService).findById(PNG_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturnJpegBytesAndContentType() {
        byte[] imageBytes = {5, 6, 7, 8};

        when(itemService.findById(JPEG_ITEM_ID))
                .thenReturn(Mono.just(
                        testData.createItem(imageBytes, JPEG_CONTENT_TYPE)
                ));

        webTestClient.get()
                .uri("/items/{id}/image", JPEG_ITEM_ID)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.IMAGE_JPEG)
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectBody(byte[].class).isEqualTo(imageBytes);

        verify(itemService).findById(JPEG_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn404WhenImageIsNull() {
        when(itemService.findById(NULL_IMAGE_ITEM_ID))
                .thenReturn(Mono.just(
                        testData.createItem(null, PNG_CONTENT_TYPE)
                ));

        webTestClient.get()
                .uri("/items/{id}/image", NULL_IMAGE_ITEM_ID)
                .exchange()
                .expectStatus().isNotFound();

        verify(itemService).findById(NULL_IMAGE_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn404WhenImageIsEmpty() {
        when(itemService.findById(EMPTY_IMAGE_ITEM_ID))
                .thenReturn(Mono.just(
                        testData.createItem(new byte[0], PNG_CONTENT_TYPE)
                ));

        webTestClient.get()
                .uri("/items/{id}/image", EMPTY_IMAGE_ITEM_ID)
                .exchange()
                .expectStatus().isNotFound();

        verify(itemService).findById(EMPTY_IMAGE_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn404WhenItemDoesNotExist() {
        when(itemService.findById(MISSING_ITEM_ID))
                .thenReturn(Mono.error(
                        new ResponseStatusException(HttpStatus.NOT_FOUND)
                ));

        webTestClient.get()
                .uri("/items/{id}/image", MISSING_ITEM_ID)
                .exchange()
                .expectStatus().isNotFound();

        verify(itemService).findById(MISSING_ITEM_ID);
    }

    @Test
    void getItemImage_shouldUseOctetStreamWhenContentTypeIsNull() {
        byte[] imageBytes = {9, 10, 11};

        when(itemService.findById(NULL_CONTENT_TYPE_ITEM_ID))
                .thenReturn(Mono.just(
                        testData.createItem(imageBytes, null)
                ));

        webTestClient.get()
                .uri("/items/{id}/image", NULL_CONTENT_TYPE_ITEM_ID)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(
                        MediaType.APPLICATION_OCTET_STREAM
                )
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectBody(byte[].class).isEqualTo(imageBytes);

        verify(itemService).findById(NULL_CONTENT_TYPE_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn400WhenIdIsNotNumeric() {
        webTestClient.get()
                .uri("/items/abc/image")
                .exchange()
                .expectStatus().isBadRequest();

        verifyNoInteractions(itemService);
    }
}
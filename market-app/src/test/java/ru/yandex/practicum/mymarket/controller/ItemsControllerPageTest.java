package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.ItemService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@WebFluxTest(ItemsController.class)
class ItemsControllerPageTest {

    private static final long ITEM_ID = 1L;
    private static final long MISSING_ITEM_ID = 404L;

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private ItemService itemService;

    @MockitoBean
    private CartService cartService;

    @Test
    void getItem_shouldRenderItemPage() {
        // Arrange
        var itemDto = new ItemDto(
                ITEM_ID,
                "Test item",
                "Test description",
                "/items/1/image",
                1_200L,
                0
        );

        when(itemService.findItemDtoById(ITEM_ID))
                .thenReturn(Mono.just(itemDto));

        // Act & Assert
        webTestClient.get()
                .uri("/items/{id}", ITEM_ID)
                .exchange()
                .expectStatus().isOk()
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.TEXT_HTML)
                .expectBody(String.class)
                .value(html -> {
                    assertThat(html)
                            .contains(itemDto.title())
                            .contains(itemDto.description())
                            .contains(itemDto.imgPath());
                });

        verify(itemService).findItemDtoById(ITEM_ID);
    }

    @Test
    void getItem_shouldReturn404WhenItemDoesNotExist() {
        // Arrange
        when(itemService.findItemDtoById(MISSING_ITEM_ID))
                .thenReturn(Mono.error(
                        new ResponseStatusException(HttpStatus.NOT_FOUND)
                ));

        // Act & Assert
        webTestClient.get()
                .uri("/items/{id}", MISSING_ITEM_ID)
                .exchange()
                .expectStatus().isNotFound();

        verify(itemService).findItemDtoById(MISSING_ITEM_ID);
    }

    @Test
    void getItem_shouldReturn400WhenIdIsNotNumeric() {
        // Act & Assert
        webTestClient.get()
                .uri("/items/abc")
                .exchange()
                .expectStatus().isBadRequest();

        verifyNoInteractions(itemService, cartService);
    }
}
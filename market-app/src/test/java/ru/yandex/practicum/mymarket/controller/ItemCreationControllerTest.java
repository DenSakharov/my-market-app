package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import ru.yandex.practicum.mymarket.config.SecurityConfig;
import ru.yandex.practicum.mymarket.repository.UserRepository;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import ru.yandex.practicum.mymarket.service.ItemService;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.csrf;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockUser;

@WebFluxTest(ItemCreationController.class)
@Import(SecurityConfig.class)
class ItemCreationControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private ItemService itemService;

    @MockitoBean
    private UserRepository userRepository;

    @ParameterizedTest
    @ValueSource(longs = {0L, -100L})
    void createItem_shouldRejectNonPositivePrice(long price) {
        MultipartBodyBuilder body = new MultipartBodyBuilder();

        body.part("title", "Тестовый товар");
        body.part("description", "Описание товара");
        body.part("price", String.valueOf(price));

        body.part("image", new byte[]{1, 2, 3})
                .filename("test.png")
                .contentType(MediaType.IMAGE_PNG);

        webTestClient
                .mutateWith(mockUser("test-user").roles("USER"))
                .mutateWith(csrf())
                .post()
                .uri("/items/new")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(body.build()))
                .exchange()
                .expectStatus().isOk();

        verifyNoInteractions(itemService);
    }
}
package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.repository.UserRepository;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.*;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class SecurityIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private UserRepository userRepository;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient
                .bindToApplicationContext(applicationContext)
                .apply(springSecurity())
                .configureClient()
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/items", "/login", "/register"})
    void anonymous_shouldAccessPublicPages(String path) {
        client.get()
                .uri(path)
                .exchange()
                .expectStatus().isOk();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/cart/items",
            "/orders",
            "/orders/1",
            "/items/new"
    })
    void anonymous_shouldBeRedirectedFromProtectedPages(String path) {
        client.get()
                .uri(path)
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login$");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/buy",
            "/cart/items",
            "/items",
            "/items/1",
            "/items/new"
    })
    void anonymous_shouldNotModifyDataEvenWithCsrfToken(String path) {
        client.mutateWith(csrf())
                .post()
                .uri(path)
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login$");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/buy",
            "/cart/items",
            "/items",
            "/items/1",
            "/items/new",
            "/logout"
    })
    void authenticated_shouldNotModifyDataWithoutCsrfToken(String path) {
        client.mutateWith(mockUser("test-user").roles("USER"))
                .post()
                .uri(path)
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void registration_shouldCreateUserThroughHttpForm() {
        String username = uniqueUsername();

        client.mutateWith(csrf())
                .post()
                .uri("/register")
                .body(BodyInserters
                        .fromFormData("username", username)
                        .with("password", "test-password-123")
                        .with("confirmPassword", "test-password-123"))
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login\\?registered$");

        assertThat(userRepository.findByUsername(username).block())
                .isNotNull();
    }

    @Test
    void registration_shouldRejectMismatchedPasswords() {
        String username = uniqueUsername();

        client.mutateWith(csrf())
                .post()
                .uri("/register")
                .body(BodyInserters
                        .fromFormData("username", username)
                        .with("password", "test-password-123")
                        .with("confirmPassword", "different-password"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body ->
                        assertThat(body).contains("Пароли не совпадают"));

        assertThat(userRepository.findByUsername(username).block())
                .isNull();
    }

    @Test
    void registration_shouldRejectRequestWithoutCsrfToken() {
        String username = uniqueUsername();

        client.post()
                .uri("/register")
                .body(BodyInserters
                        .fromFormData("username", username)
                        .with("password", "test-password-123")
                        .with("confirmPassword", "test-password-123"))
                .exchange()
                .expectStatus().isForbidden();

        assertThat(userRepository.findByUsername(username).block())
                .isNull();
    }

    private String uniqueUsername() {
        return "security-" + UUID.randomUUID();
    }
}
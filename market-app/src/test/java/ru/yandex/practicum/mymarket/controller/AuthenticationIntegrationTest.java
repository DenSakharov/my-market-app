package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.model.User;
import ru.yandex.practicum.mymarket.repository.UserRepository;
import ru.yandex.practicum.mymarket.service.RegistrationService;

import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class AuthenticationIntegrationTest {

    private static final Duration TIMEOUT =
            Duration.ofSeconds(15);

    private static final String PASSWORD =
            "test-password-123";

    private static final String SESSION_COOKIE =
            "SESSION";

    private static final Pattern CSRF_INPUT = Pattern.compile(
            "<input\\b[^>]*\\bname=\"_csrf\"[^>]*>",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern INPUT_VALUE = Pattern.compile(
            "\\bvalue=\"([^\"]+)\""
    );

    @LocalServerPort
    private int port;

    @Autowired
    private RegistrationService registrationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private WebTestClient client;

    private User alice;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .responseTimeout(TIMEOUT)
                .build();

        alice = createUser();
    }

    @Test
    void login_shouldAcceptCorrectPassword() {
        Session session = login(alice);

        assertAuthenticated(session.sessionId());
    }

    @Test
    void login_shouldRejectWrongPassword() {
        Form form = openLoginForm();

        var result = submitLogin(
                form,
                alice.getUsername(),
                "wrong-password"
        )
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login\\?error$")
                .expectBody()
                .returnResult();

        assertAnonymous(sessionAfter(
                result, form.sessionId()));
    }

    @Test
    void login_shouldRejectUnknownUser() {
        Form form = openLoginForm();

        var result = submitLogin(
                form,
                uniqueUsername(),
                PASSWORD
        )
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login\\?error$")
                .expectBody()
                .returnResult();

        assertAnonymous(sessionAfter(
                result, form.sessionId()));
    }

    @Test
    void login_shouldRejectDisabledUser() {
        User disabled = userRepository.save(
                new User(
                        uniqueUsername(),
                        passwordEncoder.encode(PASSWORD),
                        false
                )
        ).block(TIMEOUT);

        assertThat(disabled).isNotNull();

        Form form = openLoginForm();

        var result = submitLogin(
                form,
                disabled.getUsername(),
                PASSWORD
        )
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login\\?error$")
                .expectBody()
                .returnResult();

        assertAnonymous(sessionAfter(
                result, form.sessionId()));
    }

    @Test
    void login_shouldRejectMissingCsrfToken() {
        Form form = openLoginForm();

        client.post()
                .uri("/login")
                .cookie(SESSION_COOKIE, form.sessionId())
                .body(BodyInserters
                        .fromFormData(
                                "username", alice.getUsername())
                        .with("password", PASSWORD))
                .exchange()
                .expectStatus().isForbidden();

        assertAnonymous(form.sessionId());
    }

    @Test
    void login_shouldRejectForgedCsrfToken() {
        Form form = openLoginForm();

        client.post()
                .uri("/login")
                .cookie(SESSION_COOKIE, form.sessionId())
                .body(BodyInserters
                        .fromFormData(
                                "username", alice.getUsername())
                        .with("password", PASSWORD)
                        .with("_csrf", "forged-token"))
                .exchange()
                .expectStatus().isForbidden();

        assertAnonymous(form.sessionId());
    }

    @Test
    void login_shouldRotateSessionId() {
        Form form = openLoginForm();

        var result = submitLogin(
                form,
                alice.getUsername(),
                PASSWORD
        )
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/items$")
                .expectBody()
                .returnResult();

        String authenticatedSessionId =
                requiredSessionCookie(result);

        assertThat(authenticatedSessionId)
                .isNotEqualTo(form.sessionId());

        assertAuthenticated(authenticatedSessionId);

        // Старый ID не должен давать доступ
        // к авторизованной сессии.
        assertAnonymous(form.sessionId());
    }

    @Test
    void protectedPage_shouldAcceptAuthenticatedSession() {
        Session session = login(alice);

        assertAuthenticated(session.sessionId());

        client.get()
                .uri("/items/new")
                .cookie(SESSION_COOKIE, session.sessionId())
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void logout_shouldRejectMissingCsrfAndPreserveSession() {
        Session session = login(alice);

        client.post()
                .uri("/logout")
                .cookie(SESSION_COOKIE, session.sessionId())
                .exchange()
                .expectStatus().isForbidden();

        assertAuthenticated(session.sessionId());
    }

    @Test
    void logout_shouldInvalidateSession() {
        Session session = login(alice);

        Form logoutForm = openLogoutForm(session);

        submitLogout(logoutForm)
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login\\?logout$");

        assertAnonymous(logoutForm.sessionId());
    }

    @Test
    void logout_shouldRejectRepeatedUseOfOldCookie() {
        Session session = login(alice);

        Form logoutForm = openLogoutForm(session);

        String oldSessionId = logoutForm.sessionId();

        submitLogout(logoutForm)
                .expectStatus().is3xxRedirection();

        // Имитируем повторное использование
        // сохранённой до logout cookie.
        for (int i = 0; i < 3; i++) {
            assertAnonymous(oldSessionId);
        }

        client.get()
                .uri("/items/new")
                .cookie(SESSION_COOKIE, oldSessionId)
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login$");
    }

    @Test
    void logout_shouldNotInvalidateAnotherUsersSession() {
        User bob = createUser();

        Session aliceSession = login(alice);
        Session bobSession = login(bob);

        assertThat(aliceSession.sessionId())
                .isNotEqualTo(bobSession.sessionId());

        Form aliceLogoutForm =
                openLogoutForm(aliceSession);

        submitLogout(aliceLogoutForm)
                .expectStatus().is3xxRedirection();

        assertAnonymous(aliceLogoutForm.sessionId());
        assertAuthenticated(bobSession.sessionId());
    }

    @Test
    void csrfToken_shouldNotBeReusableInAnotherSession() {
        User bob = createUser();

        Session aliceSession = login(alice);
        Session bobSession = login(bob);

        Form aliceForm = openLogoutForm(aliceSession);
        Form bobForm = openLogoutForm(bobSession);

        client.post()
                .uri("/logout")
                .cookie(SESSION_COOKIE, bobForm.sessionId())
                .body(BodyInserters.fromFormData(
                        "_csrf", aliceForm.csrfToken()))
                .exchange()
                .expectStatus().isForbidden();

        assertAuthenticated(aliceForm.sessionId());
        assertAuthenticated(bobForm.sessionId());

        // Собственный токен Bob должен работать.
        submitLogout(bobForm)
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login\\?logout$");

        assertAnonymous(bobForm.sessionId());
        assertAuthenticated(aliceForm.sessionId());
    }

    private Session login(User user) {
        Form form = openLoginForm();

        var result = submitLogin(
                form,
                user.getUsername(),
                PASSWORD
        )
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/items$")
                .expectBody()
                .returnResult();

        return new Session(requiredSessionCookie(result));
    }

    private Form openLoginForm() {
        var result = client.get()
                .uri("/login")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult();

        return new Form(
                requiredSessionCookie(result),
                extractCsrfToken(result.getResponseBody())
        );
    }

    private Form openLogoutForm(Session session) {
        var result = client.get()
                .uri("/logout")
                .cookie(SESSION_COOKIE, session.sessionId())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult();

        return new Form(
                sessionAfter(result, session.sessionId()),
                extractCsrfToken(result.getResponseBody())
        );
    }

    private WebTestClient.ResponseSpec submitLogin(
            Form form,
            String username,
            String password) {

        return client.post()
                .uri("/login")
                .cookie(SESSION_COOKIE, form.sessionId())
                .body(BodyInserters
                        .fromFormData("username", username)
                        .with("password", password)
                        .with("_csrf", form.csrfToken()))
                .exchange();
    }

    private WebTestClient.ResponseSpec submitLogout(
            Form form) {

        return client.post()
                .uri("/logout")
                .cookie(SESSION_COOKIE, form.sessionId())
                .body(BodyInserters.fromFormData(
                        "_csrf", form.csrfToken()))
                .exchange();
    }

    private void assertAuthenticated(String sessionId) {
        client.get()
                .uri("/orders")
                .cookie(SESSION_COOKIE, sessionId)
                .exchange()
                .expectStatus().isOk();
    }

    private void assertAnonymous(String sessionId) {
        client.get()
                .uri("/orders")
                .cookie(SESSION_COOKIE, sessionId)
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login$");
    }

    private String requiredSessionCookie(
            EntityExchangeResult<?> result) {

        var cookie = result.getResponseCookies()
                .getFirst(SESSION_COOKIE);

        assertThat(cookie)
                .as("Сервер должен установить SESSION cookie")
                .isNotNull();

        assertThat(cookie.getValue()).isNotBlank();

        return cookie.getValue();
    }

    private String sessionAfter(
            EntityExchangeResult<?> result,
            String previousSessionId) {

        var cookie = result.getResponseCookies()
                .getFirst(SESSION_COOKIE);

        return cookie == null
                ? previousSessionId
                : cookie.getValue();
    }

    private String extractCsrfToken(String html) {
        assertThat(html).isNotNull();

        var inputMatcher = CSRF_INPUT.matcher(html);

        assertThat(inputMatcher.find())
                .as("Форма должна содержать CSRF-токен")
                .isTrue();

        var valueMatcher =
                INPUT_VALUE.matcher(inputMatcher.group());

        assertThat(valueMatcher.find())
                .as("CSRF-токен должен иметь значение")
                .isTrue();

        return valueMatcher.group(1);
    }

    private User createUser() {
        User user = registrationService.register(
                uniqueUsername(), PASSWORD
        ).block(TIMEOUT);

        assertThat(user).isNotNull();

        return user;
    }

    private String uniqueUsername() {
        return "auth-" + UUID.randomUUID();
    }

    private record Form(
            String sessionId,
            String csrfToken
    ) {}

    private record Session(
            String sessionId
    ) {}
}
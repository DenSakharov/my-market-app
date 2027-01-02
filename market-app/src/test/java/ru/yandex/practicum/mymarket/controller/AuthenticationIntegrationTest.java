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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.r2dbc.core.DatabaseClient;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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

    @Autowired
    private DatabaseClient databaseClient;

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

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg"})
    void upload_shouldSaveValidImage(String format)
            throws IOException {

        Session session = login(alice);
        Form form = openUploadForm(session);

        String title = uniqueItemTitle();
        byte[] image = createImage(format);

        MediaType mediaType = format.equals("png")
                ? MediaType.IMAGE_PNG
                : MediaType.IMAGE_JPEG;

        submitUpload(
                form.sessionId(),
                form.csrfToken(),
                title,
                image,
                format,
                mediaType
        )
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/items$");

        assertThat(countItems(title)).isEqualTo(1L);

        Long itemId = databaseClient.sql("""
                    SELECT id FROM items
                    WHERE title = :title
                    """)
                .bind("title", title)
                .map((row, metadata) ->
                        row.get("id", Long.class))
                .one()
                .block(TIMEOUT);

        assertThat(itemId).isNotNull();

        // Изображение должно быть доступно
        // даже неавторизованному пользователю.
        client.get()
                .uri("/items/{id}/image", itemId)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentType(mediaType)
                .expectBody(byte[].class)
                .value(actual -> assertThat(actual)
                        .containsExactly(image));

        client.get()
                .uri("/items/{id}", itemId)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(html -> assertThat(html)
                        .contains(title)
                        .contains("/items/" + itemId + "/image"));
    }

    @Test
    void upload_shouldRejectMissingCsrfToken()
            throws IOException {

        Form form = openUploadForm(login(alice));
        String title = uniqueItemTitle();

        submitUpload(
                form.sessionId(),
                null,
                title,
                createImage("png"),
                "png",
                MediaType.IMAGE_PNG
        )
                .expectStatus().isForbidden();

        assertThat(countItems(title)).isZero();
    }

    @Test
    void upload_shouldRejectForgedCsrfToken()
            throws IOException {

        Form form = openUploadForm(login(alice));
        String title = uniqueItemTitle();

        submitUpload(
                form.sessionId(),
                "forged-token",
                title,
                createImage("png"),
                "png",
                MediaType.IMAGE_PNG
        )
                .expectStatus().isForbidden();

        assertThat(countItems(title)).isZero();
    }

    @Test
    void upload_shouldRejectAnonymousUser()
            throws IOException {

        Form form = openLoginForm();
        String title = uniqueItemTitle();

        submitUpload(
                form.sessionId(),
                form.csrfToken(),
                title,
                createImage("png"),
                "png",
                MediaType.IMAGE_PNG
        )
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches(
                        "Location", ".*/login$");

        assertThat(countItems(title)).isZero();
    }

    @Test
    void upload_shouldRejectInvalidatedSession()
            throws IOException {

        Session session = login(alice);
        Form uploadForm = openUploadForm(session);
        Form logoutForm = openLogoutForm(session);

        submitLogout(logoutForm)
                .expectStatus().is3xxRedirection();

        String title = uniqueItemTitle();

        submitUpload(
                uploadForm.sessionId(),
                uploadForm.csrfToken(),
                title,
                createImage("png"),
                "png",
                MediaType.IMAGE_PNG
        )
                .expectStatus().isForbidden();

        assertThat(countItems(title)).isZero();
    }

    @Test
    void upload_shouldRejectCsrfFromAnotherSession()
            throws IOException {

        User bob = createUser();

        Form aliceForm = openUploadForm(login(alice));
        Form bobForm = openUploadForm(login(bob));

        String title = uniqueItemTitle();

        submitUpload(
                bobForm.sessionId(),
                aliceForm.csrfToken(),
                title,
                createImage("png"),
                "png",
                MediaType.IMAGE_PNG
        )
                .expectStatus().isForbidden();

        assertThat(countItems(title)).isZero();
    }

    @Test
    void upload_shouldRejectCorruptedImage() {
        Form form = openUploadForm(login(alice));
        String title = uniqueItemTitle();

        byte[] corruptedImage = {
                (byte) 0x89, 0x50, 0x4E, 0x47,
                0x0D, 0x0A, 0x1A, 0x0A
        };

        submitUpload(
                form.sessionId(),
                form.csrfToken(),
                title,
                corruptedImage,
                "png",
                MediaType.IMAGE_PNG
        )
                .expectStatus().isOk();

        assertThat(countItems(title)).isZero();
    }

    @Test
    void upload_shouldRejectTextDisguisedAsImage() {
        Form form = openUploadForm(login(alice));
        String title = uniqueItemTitle();

        byte[] fakeImage = """
            This is not an image.
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        submitUpload(
                form.sessionId(),
                form.csrfToken(),
                title,
                fakeImage,
                "png",
                MediaType.IMAGE_PNG
        )
                .expectStatus().isOk();

        assertThat(countItems(title)).isZero();
    }

    @Test
    void upload_shouldRejectFileInsteadOfCsrfToken()
            throws IOException {

        Form form = openUploadForm(login(alice));
        String title = uniqueItemTitle();

        var body = new MultipartBodyBuilder();

        body.part("_csrf", new byte[]{1, 2, 3})
                .filename("csrf.txt")
                .contentType(MediaType.TEXT_PLAIN);

        body.part("title", title);
        body.part("description", "Integration test image");
        body.part("price", "100");

        body.part("image", createImage("png"))
                .filename("test.png")
                .contentType(MediaType.IMAGE_PNG);

        client.post()
                .uri("/items/new")
                .cookie(SESSION_COOKIE, form.sessionId())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(body.build()))
                .exchange()
                .expectStatus().isForbidden();

        assertThat(countItems(title)).isZero();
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

    private Form openUploadForm(Session session) {
        var result = client.get()
                .uri("/items/new")
                .cookie(SESSION_COOKIE, session.sessionId())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult();

        assertThat(result.getResponseBody())
                .contains("multipart/form-data");

        return new Form(
                sessionAfter(result, session.sessionId()),
                extractCsrfToken(result.getResponseBody())
        );
    }

    private WebTestClient.ResponseSpec submitUpload(
            String sessionId,
            String csrfToken,
            String title,
            byte[] image,
            String extension,
            MediaType mediaType
    ) {
        var body = new MultipartBodyBuilder();

        if (csrfToken != null) {
            body.part("_csrf", csrfToken);
        }

        body.part("title", title);
        body.part("description", "Integration test image");
        body.part("price", "100");

        body.part("image", image)
                .filename("test." + extension)
                .contentType(mediaType);

        return client.post()
                .uri("/items/new")
                .cookie(SESSION_COOKIE, sessionId)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(body.build()))
                .exchange();
    }

    private byte[] createImage(String format)
            throws IOException {

        var image = new BufferedImage(
                16,
                16,
                BufferedImage.TYPE_INT_RGB
        );

        image.setRGB(0, 0, 0x00FF00);

        try (var output = new ByteArrayOutputStream()) {
            assertThat(ImageIO.write(image, format, output))
                    .isTrue();

            return output.toByteArray();
        }
    }

    private String uniqueItemTitle() {
        return "upload-test-" + UUID.randomUUID();
    }

    private long countItems(String title) {
        Long count = databaseClient.sql("""
                    SELECT COUNT(*) FROM items
                    WHERE title = :title
                    """)
                .bind("title", title)
                .map((row, metadata) ->
                        row.get(0, Long.class))
                .one()
                .block(TIMEOUT);

        assertThat(count).isNotNull();

        return count;
    }
}
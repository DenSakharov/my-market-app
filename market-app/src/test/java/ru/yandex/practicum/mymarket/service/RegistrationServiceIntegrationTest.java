package ru.yandex.practicum.mymarket.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import reactor.test.StepVerifier;
import ru.yandex.practicum.mymarket.config.TestcontainersConfig;
import ru.yandex.practicum.mymarket.repository.UserRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import ru.yandex.practicum.mymarket.model.User;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class RegistrationServiceIntegrationTest {

    private static final String PASSWORD = "test-password-123";
    private static final Duration TIMEOUT =
            Duration.ofSeconds(30);

    @Autowired
    private RegistrationService registrationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DatabaseClient databaseClient;

    @Test
    void register_shouldPersistUserWithEncodedPasswordAndCartLock() {
        String username = uniqueUsername();

        StepVerifier.create(
                        registrationService.register(username, PASSWORD)
                                .flatMap(user ->
                                        userRepository.findByUsername(username))
                                .flatMap(user -> {
                                    assertThat(user.getId()).isNotNull();
                                    assertThat(user.getUsername()).isEqualTo(username);
                                    assertThat(user.isEnabled()).isTrue();

                                    assertThat(user.getPasswordHash())
                                            .isNotEqualTo(PASSWORD);

                                    assertThat(passwordEncoder.matches(
                                            PASSWORD,
                                            user.getPasswordHash()
                                    )).isTrue();

                                    return databaseClient.sql("""
                                            SELECT COUNT(*)
                                            FROM cart_lock
                                            WHERE user_id = :userId
                                            """)
                                            .bind("userId", user.getId())
                                            .mapValue(Long.class)
                                            .one();
                                })
                )
                .expectNext(1L)
                .verifyComplete();
    }

    @Test
    void register_shouldRejectDuplicateUsername() {
        String username = uniqueUsername();

        StepVerifier.create(
                        registrationService.register(username, PASSWORD)
                                .then(registrationService.register(
                                        username, "another-password"))
                )
                .expectErrorMatches(error ->
                        error instanceof IllegalArgumentException
                                && "Пользователь уже существует"
                                .equals(error.getMessage()))
                .verify();

        StepVerifier.create(userRepository.findByUsername(username))
                .assertNext(user ->
                        assertThat(passwordEncoder.matches(
                                PASSWORD,
                                user.getPasswordHash()
                        )).isTrue())
                .verifyComplete();
    }

    @Test
    void register_shouldRejectInvalidUsername() {
        StepVerifier.create(
                        registrationService.register("ab", PASSWORD)
                )
                .expectError(IllegalArgumentException.class)
                .verify();

        StepVerifier.create(userRepository.findByUsername("ab"))
                .verifyComplete();
    }

    @Test
    void register_shouldRejectShortPassword() {
        String username = uniqueUsername();

        StepVerifier.create(
                        registrationService.register(username, "short")
                )
                .expectError(IllegalArgumentException.class)
                .verify();

        StepVerifier.create(userRepository.findByUsername(username))
                .verifyComplete();
    }

    @Test
    void register_shouldRejectPasswordExceedingBcryptByteLimit() {
        String username = uniqueUsername();

        // 37 кириллических символов занимают 74 байта в UTF-8.
        String password = "я".repeat(37);

        StepVerifier.create(
                        registrationService.register(username, password)
                )
                .expectError(IllegalArgumentException.class)
                .verify();

        StepVerifier.create(userRepository.findByUsername(username))
                .verifyComplete();
    }

    @Test
    void register_shouldCreateIndependentCartLocksForDifferentUsers() {
        StepVerifier.create(
                        registrationService.register(uniqueUsername(), PASSWORD)
                                .zipWith(registrationService.register(
                                        uniqueUsername(), PASSWORD))
                                .flatMap(users -> {
                                    Long firstId = users.getT1().getId();
                                    Long secondId = users.getT2().getId();

                                    assertThat(firstId).isNotEqualTo(secondId);

                                    return databaseClient.sql("""
                                            SELECT COUNT(*)
                                            FROM cart_lock
                                            WHERE user_id IN (:firstId, :secondId)
                                            """)
                                            .bind("firstId", firstId)
                                            .bind("secondId", secondId)
                                            .mapValue(Long.class)
                                            .one();
                                })
                )
                .expectNext(2L)
                .verifyComplete();
    }

    @Test
    void register_shouldCreateOnlyOneUserUnderConcurrentRegistration() {
        String username = uniqueUsername();

        var results = Flux.range(0, 10)
                .flatMap(index ->
                                registrationService.register(username, PASSWORD)
                                        .map(user -> true)
                                        .onErrorResume(
                                                IllegalArgumentException.class,
                                                error -> {
                                                    assertThat(error.getMessage())
                                                            .isEqualTo(
                                                                    "Пользователь уже существует");

                                                    return Mono.just(false);
                                                }),
                        10
                )
                .collectList()
                .block(TIMEOUT);

        assertThat(results).hasSize(10);

        assertThat(results.stream()
                .filter(Boolean.TRUE::equals)
                .count())
                .isEqualTo(1L);

        assertThat(results.stream()
                .filter(Boolean.FALSE::equals)
                .count())
                .isEqualTo(9L);

        Long userCount = databaseClient.sql("""
            SELECT COUNT(*)
            FROM users
            WHERE username = :username
            """)
                .bind("username", username)
                .mapValue(Long.class)
                .one()
                .block(TIMEOUT);

        assertThat(userCount).isEqualTo(1L);

        User user = userRepository.findByUsername(username)
                .block(TIMEOUT);

        assertThat(user).isNotNull();

        assertThat(passwordEncoder.matches(
                PASSWORD, user.getPasswordHash()))
                .isTrue();

        assertThat(countCartLocks(user.getId()))
                .isEqualTo(1L);
    }

    @Test
    void register_shouldCreateAllDifferentUsersConcurrently() {
        var users = Flux.range(0, 10)
                .flatMap(index ->
                                registrationService.register(
                                        uniqueUsername(), PASSWORD),
                        10)
                .collectList()
                .block(TIMEOUT);

        assertThat(users).hasSize(10);

        assertThat(users)
                .extracting(User::getId)
                .doesNotHaveDuplicates()
                .doesNotContainNull();

        assertThat(users)
                .extracting(User::getUsername)
                .doesNotHaveDuplicates();

        for (User user : users) {
            assertThat(countCartLocks(user.getId()))
                    .isEqualTo(1L);

            assertThat(userRepository
                    .findByUsername(user.getUsername())
                    .block(TIMEOUT))
                    .isNotNull();
        }
    }

    @Test
    void register_shouldRollbackUserWhenCartLockCreationFails() {
        String username = uniqueUsername();

        databaseClient.sql("""
            ALTER TABLE cart_lock
            ADD CONSTRAINT test_reject_new_cart_lock
            CHECK (false)
            NOT VALID
            """)
                .then()
                .block(TIMEOUT);

        try {
            StepVerifier.create(
                            registrationService.register(
                                    username, PASSWORD))
                    .expectErrorSatisfies(error ->
                            assertThat(error).isInstanceOf(
                                    org.springframework.dao
                                            .DataIntegrityViolationException.class))
                    .verify(TIMEOUT);

            // INSERT пользователя должен быть отменён.
            assertThat(userRepository
                    .findByUsername(username)
                    .block(TIMEOUT))
                    .isNull();

        } finally {
            databaseClient.sql("""
                ALTER TABLE cart_lock
                DROP CONSTRAINT IF EXISTS test_reject_new_cart_lock
                """)
                    .then()
                    .block(TIMEOUT);
        }

        // После устранения причины сбоя регистрация
        // того же пользователя должна работать.
        User user = registrationService
                .register(username, PASSWORD)
                .block(TIMEOUT);

        assertThat(user).isNotNull();

        assertThat(countCartLocks(user.getId()))
                .isEqualTo(1L);
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 50})
    void register_shouldAcceptUsernameLengthBoundaries(int length) {
        String username = UUID.randomUUID()
                .toString()
                .replace("-", "");

        username = username.repeat(2)
                .substring(0, length);

        User user = registrationService
                .register(username, PASSWORD)
                .block(TIMEOUT);

        assertThat(user).isNotNull();

        assertThat(user.getUsername())
                .hasSize(length);

        assertThat(countCartLocks(user.getId()))
                .isEqualTo(1L);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 51, 100})
    void register_shouldRejectInvalidUsernameLength(int length) {
        String username = "a".repeat(length);

        StepVerifier.create(
                        registrationService.register(
                                username, PASSWORD))
                .expectError(IllegalArgumentException.class)
                .verify(TIMEOUT);

        assertThat(userRepository
                .findByUsername(username)
                .block(TIMEOUT))
                .isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "user name",
            " user",
            "user ",
            "пользователь",
            "user@email.com",
            "user<script>",
            "user'--",
            "user/name",
            "user\\name",
            "user\nname",
            "user\tname"
    })
    void register_shouldRejectUnsupportedUsernameCharacters(
            String username) {

        StepVerifier.create(
                        registrationService.register(
                                username, PASSWORD))
                .expectError(IllegalArgumentException.class)
                .verify(TIMEOUT);

        assertThat(userRepository
                .findByUsername(username)
                .block(TIMEOUT))
                .isNull();
    }

    @Test
    void register_shouldAcceptSupportedUsernameCharacters() {
        String username = "User_." + UUID.randomUUID();

        User user = registrationService
                .register(username, PASSWORD)
                .block(TIMEOUT);

        assertThat(user).isNotNull();

        assertThat(user.getUsername())
                .isEqualTo(username);

        assertThat(countCartLocks(user.getId()))
                .isEqualTo(1L);
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 71, 72})
    void register_shouldAcceptValidPasswordLength(int length) {
        String username = uniqueUsername();
        String password = "a".repeat(length);

        User user = registrationService
                .register(username, password)
                .block(TIMEOUT);

        assertThat(user).isNotNull();

        assertThat(passwordEncoder.matches(
                password, user.getPasswordHash()))
                .isTrue();

        assertThat(countCartLocks(user.getId()))
                .isEqualTo(1L);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 73, 100})
    void register_shouldRejectInvalidPasswordLength(int length) {
        String username = uniqueUsername();
        String password = "a".repeat(length);

        StepVerifier.create(
                        registrationService.register(
                                username, password))
                .expectError(IllegalArgumentException.class)
                .verify(TIMEOUT);

        assertThat(userRepository
                .findByUsername(username)
                .block(TIMEOUT))
                .isNull();
    }

    @Test
    void register_shouldAcceptExactly72Utf8Bytes() {
        String password = "я".repeat(36);

        User user = registrationService
                .register(uniqueUsername(), password)
                .block(TIMEOUT);

        assertThat(user).isNotNull();

        assertThat(passwordEncoder.matches(
                password, user.getPasswordHash()))
                .isTrue();
    }

    @Test
    void register_shouldRejectExactly73Utf8Bytes() {
        String username = uniqueUsername();
        String password = "я".repeat(36) + "a";

        StepVerifier.create(
                        registrationService.register(
                                username, password))
                .expectError(IllegalArgumentException.class)
                .verify(TIMEOUT);

        assertThat(userRepository
                .findByUsername(username)
                .block(TIMEOUT))
                .isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void register_shouldRejectMissingUsername(String username) {
        StepVerifier.create(
                        registrationService.register(
                                username, PASSWORD))
                .expectError(IllegalArgumentException.class)
                .verify(TIMEOUT);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void register_shouldRejectMissingPassword(String password) {
        String username = uniqueUsername();

        StepVerifier.create(
                        registrationService.register(
                                username, password))
                .expectError(IllegalArgumentException.class)
                .verify(TIMEOUT);

        assertThat(userRepository
                .findByUsername(username)
                .block(TIMEOUT))
                .isNull();
    }

    private String uniqueUsername() {
        return "test-" + UUID.randomUUID();
    }

    private Long countCartLocks(Long userId) {
        return databaseClient.sql("""
            SELECT COUNT(*)
            FROM cart_lock
            WHERE user_id = :userId
            """)
                .bind("userId", userId)
                .mapValue(Long.class)
                .one()
                .block(TIMEOUT);
    }
}
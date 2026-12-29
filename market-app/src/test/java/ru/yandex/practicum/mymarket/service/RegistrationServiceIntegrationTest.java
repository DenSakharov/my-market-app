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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class RegistrationServiceIntegrationTest {

    private static final String PASSWORD = "test-password-123";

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

    private String uniqueUsername() {
        return "test-" + UUID.randomUUID();
    }
}
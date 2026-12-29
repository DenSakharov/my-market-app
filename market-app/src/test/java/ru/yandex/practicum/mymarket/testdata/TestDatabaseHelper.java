package ru.yandex.practicum.mymarket.testdata;

import org.springframework.r2dbc.core.DatabaseClient;
import ru.yandex.practicum.mymarket.repository.CartItemRepository;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public final class TestDatabaseHelper {

    private static final Duration TIMEOUT =
            Duration.ofSeconds(15);

    private TestDatabaseHelper() {
    }

    public static Long createUserWithCartLock(
            DatabaseClient databaseClient,
            CartItemRepository cartItemRepository) {

        Long userId = databaseClient.sql("""
                INSERT INTO users
                    (username, password_hash, enabled)
                VALUES
                    (:username, 'unused-test-hash', true)
                RETURNING id
                """)
                .bind("username", "test-" + UUID.randomUUID())
                .map((row, metadata) -> row.get("id", Long.class))
                .one()
                .block(TIMEOUT);

        assertThat(userId).isNotNull();

        cartItemRepository.createCartLock(userId)
                .block(TIMEOUT);

        return userId;
    }
}
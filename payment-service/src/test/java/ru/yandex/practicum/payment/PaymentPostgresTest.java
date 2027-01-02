package ru.yandex.practicum.payment;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.time.Duration;

public abstract class PaymentPostgresTest {

    protected static final Long USER_ID = 1L;
    protected static final Long SECOND_USER_ID = 2L;

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    private DatabaseClient database;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.r2dbc.url", () ->
                "r2dbc:postgresql://"
                        + POSTGRES.getHost()
                        + ":" + POSTGRES.getMappedPort(5432)
                        + "/" + POSTGRES.getDatabaseName());

        registry.add("spring.r2dbc.username", POSTGRES::getUsername);
        registry.add("spring.r2dbc.password", POSTGRES::getPassword);

        registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);

        registry.add("payment.initial-balance", () -> "1000");
    }

    @BeforeEach
    void resetPaymentStorage() {
        database.sql("DELETE FROM payment.payments")
                .fetch()
                .rowsUpdated()
                .then(database.sql("""
                        DELETE FROM payment.balance
                        """)
                        .fetch()
                        .rowsUpdated())
                .block(Duration.ofSeconds(10));
    }
}
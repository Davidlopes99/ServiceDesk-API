package br.com.davidlopes.servicedesk;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(InfrastructureIT.ContainerDatabase.class)
class InfrastructureIT {

    @TestConfiguration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "servicedesk.test.external-postgres", havingValue = "false", matchIfMissing = true)
    static class ContainerDatabase {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17.12")
                    .withDatabaseName("servicedesk_e1_test");
        }
    }

    @DynamicPropertySource
    static void nativePostgres(DynamicPropertyRegistry properties) {
        String url = System.getenv("SERVICEDESK_TEST_DB_URL");
        if (url == null) {
            return;
        }
        if (!url.matches("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/servicedesk_e1_test")) {
            throw new IllegalArgumentException("Use um PostgreSQL local descartável com banco servicedesk_e1_test");
        }
        properties.add("servicedesk.test.external-postgres", () -> "true");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("SERVICEDESK_TEST_DB_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("SERVICEDESK_TEST_DB_PASSWORD"));
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transaction;
    @Autowired Flyway flyway;
    @Autowired EntityManagerFactory entityManagerFactory;
    @LocalServerPort int port;

    @Test
    void establishesContextAndAppliesV1OnPostgres() {
        assertTrue(entityManagerFactory.isOpen());
        assertTrue(jdbc.queryForObject("SELECT version()", String.class).startsWith("PostgreSQL 17."));
        assertEquals(List.of("categories", "flyway_schema_history", "users"),
                jdbc.queryForList("""
                        SELECT tablename FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename
                        """, String.class));
        assertEquals(List.of("uuid", "timestamp with time zone"), jdbc.queryForList("""
                SELECT data_type FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'users'
                  AND column_name IN ('id', 'created_at')
                ORDER BY CASE column_name WHEN 'id' THEN 0 ELSE 1 END
                """, String.class));
        assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM users", Long.class));
        assertEquals(List.of("Acesso", "Equipamento", "Software"),
                jdbc.queryForList("SELECT name FROM categories ORDER BY slug", String.class));
    }

    @Test
    void aSecondFlywayRunDoesNotReapplyV1OrDuplicateCategories() {
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(List.of("1"), jdbc.queryForList("""
                SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL
                """, String.class));
        assertEquals(3L, jdbc.queryForObject("SELECT count(*) FROM categories", Long.class));
    }

    @Test
    void emailAndCategorySlugAreUnique() {
        DataIntegrityViolationException duplicateEmail = assertThrows(DataIntegrityViolationException.class,
                () -> transaction.executeWithoutResult(status -> {
                    insertUser("fixture@example.invalid", "REQUESTER");
                    insertUser("fixture@example.invalid", "REQUESTER");
                }));
        assertSqlState("23505", duplicateEmail);
        assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM users", Long.class));

        assertSqlState("23505", assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO categories (id, slug, name) VALUES (?, ?, ?)",
                        UUID.randomUUID(), "acesso", "Fixture")));
    }

    @Test
    void rejectsInvalidRolesAndMissingRequiredValues() {
        assertSqlState("23514", assertThrows(DataIntegrityViolationException.class,
                () -> insertUser("fixture@example.invalid", "OWNER")));
        assertSqlState("23502", assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO categories (id, slug, name) VALUES (?, ?, NULL)",
                        UUID.randomUUID(), "fixture")));
    }

    @Test
    void healthExposesOnlyTheStatus() throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = get(client, "/actuator/health");
            assertEquals(200, response.statusCode());
            assertEquals("{\"status\":\"UP\"}", response.body());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/env", "/actuator/configprops", "/actuator/health/liveness"})
    void actuatorDoesNotExposeOtherEndpoints(String path) throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            assertEquals(404, get(client, path).statusCode());
        }
    }

    private HttpResponse<String> get(HttpClient client, String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void insertUser(String email, String role) {
        jdbc.update("""
                INSERT INTO users (id, email_normalized, display_name, password_hash, role)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), email, "Fixture", "placeholder-not-an-auth-hash", role);
    }

    private void assertSqlState(String state, DataIntegrityViolationException error) {
        assertEquals(state, assertInstanceOf(SQLException.class, error.getMostSpecificCause()).getSQLState());
    }
}

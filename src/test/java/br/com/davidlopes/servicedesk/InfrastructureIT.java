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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
class InfrastructureIT extends PostgresIntegrationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transaction;
    @Autowired Flyway flyway;
    @Autowired EntityManagerFactory entityManagerFactory;
    @LocalServerPort int port;

    @Test
    void establishesContextAndAppliesMigrationsOnPostgres() {
        assertTrue(entityManagerFactory.isOpen());
        assertTrue(jdbc.queryForObject("SELECT version()", String.class).startsWith("PostgreSQL 17."));
        assertEquals(List.of("categories", "comments", "flyway_schema_history", "ticket_events", "tickets", "users"),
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
    void aSecondFlywayRunDoesNotReapplyMigrationsOrDuplicateCategories() {
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(List.of("1", "2", "3"), jdbc.queryForList("""
                SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank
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

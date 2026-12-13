package br.com.davidlopes.servicedesk;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import tools.jackson.databind.json.JsonMapper;

import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

abstract class TicketHttpTest extends PostgresIntegrationTest {
    static final String TICKETS = "/api/v1/tickets";
    static final String CATEGORIES = "/api/v1/categories";
    static final UUID CATEGORY = UUID.fromString("3f5a152d-60e1-4fb1-8ef9-3f206ab1082b");
    static final String DESCRIPTION = "Conta de teste ficou sem acesso ao ambiente.";

    private static final String PASSWORD = "Only a ticket test password!";
    private final List<UUID> accounts = new ArrayList<>();

    @LocalServerPort int port;
    @Autowired JsonMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    record Account(UUID id, String email) {
    }

    @AfterEach
    void removeFixtures() {
        for (UUID id : accounts) {
            jdbc.update("DELETE FROM ticket_events WHERE ticket_id IN (SELECT id FROM tickets WHERE requester_id = ?)", id);
        }
        for (UUID id : accounts) {
            jdbc.update("DELETE FROM tickets WHERE requester_id = ?", id);
        }
        for (UUID id : accounts) {
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    Account account(String role) {
        UUID id = UUID.randomUUID();
        String email = id + "@ticket-test.invalid";
        jdbc.update("INSERT INTO users(id,email_normalized,display_name,password_hash,role) VALUES (?,?,?,?,?)",
                id, email, "Perfil " + role, encoder.encode(PASSWORD), role);
        accounts.add(id);
        return new Account(id, email);
    }

    AuthHttpClient browser() {
        return new AuthHttpClient(port, mapper);
    }

    void login(AuthHttpClient browser, Account account) throws Exception {
        assertEquals(204, browser.login(account.email(), PASSWORD, browser.csrf()).statusCode());
    }

    String request(String title, String description, Object priority, UUID category) {
        return mapper.writeValueAsString(Map.of("title", title, "description", description,
                "priority", priority, "categoryId", category));
    }

    String request() {
        return request("Acesso ao ambiente", DESCRIPTION, "HIGH", CATEGORY);
    }

    HttpResponse<String> open(AuthHttpClient browser, String body) throws Exception {
        return browser.post(TICKETS, JSON, body, browser.csrf());
    }

    void problem(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));
        var body = mapper.readTree(response.body());
        assertEquals(status, body.path("status").asInt());
        assertEquals(code, body.path("code").asText());
        assertEquals(response.headers().firstValue("X-Request-Id").orElseThrow(), body.path("requestId").asText());
    }

    long countTickets(Account requester) {
        return jdbc.queryForObject("SELECT count(*) FROM tickets WHERE requester_id = ?", Long.class, requester.id());
    }
}

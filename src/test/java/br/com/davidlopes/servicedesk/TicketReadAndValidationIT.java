package br.com.davidlopes.servicedesk;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles("local")
class TicketReadAndValidationIT extends TicketHttpTest {

    @ParameterizedTest
    @ValueSource(strings = {"REQUESTER", "TECHNICIAN", "ADMIN"})
    void listsSeedCategoriesInSlugOrderForEachRole(String role) throws Exception {
        try (var browser = browser()) {
            problem(browser.get(CATEGORIES), 401, "AUTHENTICATION_REQUIRED");
            login(browser, account(role));
            var response = browser.get(CATEGORIES);
            assertEquals(200, response.statusCode());
            var body = browser.json(response);
            assertEquals(3, body.size());
            assertEquals(List.of("acesso", "equipamento", "software"),
                    jdbc.queryForList("SELECT slug FROM categories ORDER BY slug", String.class));
            assertEquals("acesso", body.get(0).get("slug").asText());
            assertEquals("equipamento", body.get(1).get("slug").asText());
            assertEquals("software", body.get(2).get("slug").asText());
            assertEquals(3, body.get(0).size());
            assertEquals("Acesso", body.get(0).get("name").asText());
            assertEquals(CATEGORY.toString(), body.get(0).get("id").asText());
            var attempt = browser.post(CATEGORIES, JSON, "{}", browser.csrf());
            problem(attempt, 405, "METHOD_NOT_ALLOWED");
            assertEquals(body, browser.json(browser.get(CATEGORIES)));
        }
    }

    @Test
    void appliesVisibilityBeforeReadingDetailsAndDoesNotExposePrivateAccountData() throws Exception {
        Account owner = account("REQUESTER");
        Account other = account("REQUESTER");
        Account technician = account("TECHNICIAN");
        Account secondTechnician = account("TECHNICIAN");
        Account admin = account("ADMIN");
        UUID open = ticket(owner, null, CATEGORY, "OPEN", "HIGH");
        UUID assigned = ticket(owner, technician, CATEGORY, "IN_PROGRESS", "LOW");
        UUID otherOpen = ticket(other, null, CATEGORY, "OPEN", "MEDIUM");

        try (var browser = browser()) {
            problem(browser.get(TICKETS + "/" + open), 401, "AUTHENTICATION_REQUIRED");
            login(browser, owner);
            var own = browser.get(TICKETS + "/" + open);
            assertEquals(200, own.statusCode());
            var detail = browser.json(own);
            assertEquals(owner.id().toString(), detail.get("requester").get("id").asText());
            assertEquals(2, detail.get("requester").size());
            assertTrue(detail.get("assignee").isNull());
            assertFalse(own.body().contains(owner.email()));
            assertFalse(detail.has("version"));
            assertFalse(own.body().contains("password"));
            problem(browser.get(TICKETS + "/" + otherOpen), 404, "NOT_FOUND");
        }
        try (var browser = browser()) {
            login(browser, other);
            var invisible = browser.get(TICKETS + "/" + open);
            var missing = browser.get(TICKETS + "/" + UUID.randomUUID());
            problem(invisible, 404, "NOT_FOUND");
            problem(missing, 404, "NOT_FOUND");
            var invisibleBody = (tools.jackson.databind.node.ObjectNode) browser.json(invisible);
            var missingBody = (tools.jackson.databind.node.ObjectNode) browser.json(missing);
            invisibleBody.remove(List.of("instance", "requestId"));
            missingBody.remove(List.of("instance", "requestId"));
            assertEquals(missingBody, invisibleBody);
        }
        try (var browser = browser()) {
            login(browser, technician);
            assertEquals(200, browser.get(TICKETS + "/" + open).statusCode());
            var mine = browser.get(TICKETS + "/" + assigned);
            assertEquals(200, mine.statusCode());
            var assignee = browser.json(mine).get("assignee");
            assertEquals(2, assignee.size());
            assertEquals(technician.id().toString(), assignee.get("id").asText());
        }
        try (var browser = browser()) {
            login(browser, secondTechnician);
            assertEquals(200, browser.get(TICKETS + "/" + open).statusCode());
            problem(browser.get(TICKETS + "/" + assigned), 404, "NOT_FOUND");
        }
        try (var browser = browser()) {
            login(browser, admin);
            assertEquals(200, browser.get(TICKETS + "/" + assigned).statusCode());
            assertEquals(200, browser.get(TICKETS + "/" + otherOpen).statusCode());
            problem(browser.get(TICKETS + "/not-a-uuid"), 400, "VALIDATION_ERROR");
        }
    }

    @Test
    void openingRejectsInvalidOrClientControlledValuesBeforeInvokingTheExercise() throws Exception {
        Account requester = account("REQUESTER");
        try (var browser = browser()) {
            problem(browser.post(TICKETS, JSON, request(), browser.csrf()), 401, "AUTHENTICATION_REQUIRED");
            login(browser, requester);
            problem(browser.post(TICKETS, JSON, request(), null), 403, "INVALID_CSRF_TOKEN");
            var token = browser.csrf();
            problem(browser.post(TICKETS, JSON, request(), new AuthHttpClient.Csrf(token.header(), "invalid")),
                    403, "INVALID_CSRF_TOKEN");
            problem(browser.post(TICKETS, "text/plain", request(), token), 415, "UNSUPPORTED_MEDIA_TYPE");
            for (String invalid : List.of(
                    request("  x  ", DESCRIPTION, "HIGH", CATEGORY),
                    request("x".repeat(121), DESCRIPTION, "HIGH", CATEGORY),
                    request("Acesso ao ambiente", "curta", "HIGH", CATEGORY),
                    request("Acesso ao ambiente", "a".repeat(4001), "HIGH", CATEGORY),
                    request("Acesso ao ambiente", DESCRIPTION, "URGENT", CATEGORY),
                    request("Acesso ao ambiente", DESCRIPTION, 0, CATEGORY))) {
                problem(open(browser, invalid), 400, "VALIDATION_ERROR");
            }
            String payload = request();
            for (String extra : List.of("\"requesterId\":null", "\"assigneeId\":null", "\"version\":0",
                    "\"status\":\"CLOSED\"", "\"unknown\":true")) {
                problem(open(browser, payload.substring(0, payload.length() - 1) + "," + extra + "}"),
                        400, "VALIDATION_ERROR");
            }
            problem(open(browser, request("Acesso ao ambiente", DESCRIPTION, "HIGH", UUID.randomUUID())),
                    404, "NOT_FOUND");
            assertEquals(0L, countTickets(requester));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"TECHNICIAN", "ADMIN"})
    void onlyRequesterCanOpenATicket(String role) throws Exception {
        Account account = account(role);
        try (var browser = browser()) {
            login(browser, account);
            problem(open(browser, request()), 403, "ACCESS_DENIED");
            assertEquals(0L, countTickets(account));
        }
    }

    @Test
    void postgresEnforcesReferencesDomainsAndEventShape() {
        Account requester = account("REQUESTER");
        Account tech = account("TECHNICIAN");
        assertState("23503", () -> ticket(requester, null, UUID.randomUUID(), "OPEN", "HIGH"));
        assertState("23503", () -> ticket(new Account(UUID.randomUUID(), ""), null, CATEGORY, "OPEN", "HIGH"));
        assertState("23503", () -> ticket(requester, new Account(UUID.randomUUID(), ""), CATEGORY, "IN_PROGRESS", "HIGH"));
        assertState("23514", () -> ticket(requester, tech, CATEGORY, "OPEN", "HIGH"));
        assertState("23514", () -> ticket(requester, null, CATEGORY, "RESOLVED", "HIGH"));
        assertState("23514", () -> ticket(requester, tech, CATEGORY, "UNKNOWN", "HIGH"));
        assertState("23514", () -> ticket(requester, null, CATEGORY, "OPEN", "URGENT"));

        UUID ticket = ticket(requester, null, CATEGORY, "OPEN", "LOW");
        assertState("23514", () -> jdbc.update("""
                INSERT INTO ticket_events (ticket_id, actor_id, kind, created_at) VALUES (?, ?, 'CREATED', now())
                """, ticket, requester.id()));
        assertState("23503", () -> jdbc.update("DELETE FROM users WHERE id = ?", requester.id()));
        assertState("23503", () -> jdbc.update("DELETE FROM categories WHERE id = ?", CATEGORY));
        jdbc.update("""
                INSERT INTO ticket_events (ticket_id, actor_id, kind, to_status, created_at)
                VALUES (?, ?, 'CREATED', 'OPEN', now())
                """, ticket, requester.id());
        assertState("23503", () -> jdbc.update("DELETE FROM tickets WHERE id = ?", ticket));
    }

    private UUID ticket(Account requester, Account assignee, UUID category, String status, String priority) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO tickets (id, requester_id, assignee_id, category_id, title, description, priority, status,
                    version, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'Chamado de teste', ?, ?, ?, 0, now(), now())
                """, id, requester.id(), assignee == null ? null : assignee.id(), category, DESCRIPTION, priority, status);
        return id;
    }

    private void assertState(String code, org.junit.jupiter.api.function.Executable operation) {
        var error = assertThrows(DataIntegrityViolationException.class, operation);
        assertEquals(code, assertInstanceOf(SQLException.class, error.getMostSpecificCause()).getSQLState());
    }
}

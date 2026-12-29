package br.com.davidlopes.servicedesk;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties =
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=br.com.davidlopes.servicedesk.TicketListSqlCapture")
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles("local")
class TicketSummaryIT extends TicketHttpTest {

    private static final OffsetDateTime BASE_TIME = OffsetDateTime.parse("2026-12-13T16:00:00Z");

    @Test
    void returnsRoleScopedCountsInASingleGroupedSqlQuery() throws Exception {
        Account owner = account("REQUESTER");
        Account other = account("REQUESTER");
        Account tech = account("TECHNICIAN");
        Account secondTech = account("TECHNICIAN");
        Account admin = account("ADMIN");

        insert(owner, null, "OPEN", "Aberto do solicitante principal");
        insert(other, null, "OPEN", "Aberto de outro solicitante");
        insert(owner, tech, "IN_PROGRESS", "Em atendimento com tech 1");
        insert(other, secondTech, "IN_PROGRESS", "Em atendimento com tech 2");
        insert(owner, secondTech, "RESOLVED", "Resolvido por tech 2");
        insert(owner, tech, "CLOSED", "Encerrado de tech 1");

        try (var client = browser()) {
            problem(client.get(TICKETS + "/summary"), 401, "AUTHENTICATION_REQUIRED");
        }

        // Requester sees only own tickets: 1 OPEN, 1 IN_PROGRESS, 1 RESOLVED, 1 CLOSED (total 4)
        assertSummary(owner, 1, 1, 1, 1, 4, true);
        // Other requester sees only own tickets: 1 OPEN, 1 IN_PROGRESS (total 2)
        assertSummary(other, 1, 1, 0, 0, 2, true);
        // Tech 1 sees all unassigned OPEN (2) + own assigned IN_PROGRESS (1) + own CLOSED (1) = total 4
        assertSummary(tech, 2, 1, 0, 1, 4, true);
        // Tech 2 sees all unassigned OPEN (2) + own assigned IN_PROGRESS (1) + own RESOLVED (1) = total 4
        assertSummary(secondTech, 2, 1, 1, 0, 4, true);
        // Admin sees all 6 tickets: 2 OPEN, 2 IN_PROGRESS, 1 RESOLVED, 1 CLOSED
        assertSummary(admin, 2, 2, 1, 1, 6, false);
    }

    @Test
    void updatesCountsImmediatelyAcrossLifecycleTransitions() throws Exception {
        Account requester = account("REQUESTER");
        Account tech = account("TECHNICIAN");

        try (var reqClient = browser(); var techClient = browser()) {
            login(reqClient, requester);
            login(techClient, tech);
            assertCounts(fetchSummary(reqClient), 0, 0, 0, 0, 0);

            String openBody = """
                    {"title":"Resumo em tempo real","description":"Verifica contagem por estado.","priority":"MEDIUM","categoryId":"%s"}
                    """.formatted(CATEGORY);
            var created = reqClient.post(TICKETS, AuthHttpClient.JSON, openBody, reqClient.csrf());
            assertEquals(201, created.statusCode());
            UUID id = UUID.fromString(reqClient.json(created).path("id").asText());
            assertCounts(fetchSummary(reqClient), 1, 0, 0, 0, 1);

            assertEquals(200, techClient.post(TICKETS + "/" + id + "/assignments", AuthHttpClient.JSON, "{}",
                    techClient.csrf()).statusCode());
            assertCounts(fetchSummary(reqClient), 0, 1, 0, 0, 1);

            assertEquals(200, techClient.post(TICKETS + "/" + id + "/transitions", AuthHttpClient.JSON,
                    "{\"targetStatus\":\"RESOLVED\"}", techClient.csrf()).statusCode());
            assertCounts(fetchSummary(reqClient), 0, 0, 1, 0, 1);

            assertEquals(200, reqClient.post(TICKETS + "/" + id + "/transitions", AuthHttpClient.JSON,
                    "{\"targetStatus\":\"CLOSED\"}", reqClient.csrf()).statusCode());
            assertCounts(fetchSummary(reqClient), 0, 0, 0, 1, 1);
        }
    }

    private void assertSummary(Account account, int open, int inProgress, int resolved, int closed, int total,
            boolean expectsWhere) throws Exception {
        try (var client = browser()) {
            login(client, account);
            TicketListSqlCapture.clear();
            JsonNode body = fetchSummary(client);
            assertCounts(body, open, inProgress, resolved, closed, total);
            List<String> queries = TicketListSqlCapture.queries();
            assertEquals(1, queries.size(), () -> "Expected single GROUP BY SQL query, got: " + queries);
            String sql = queries.get(0).toLowerCase();
            assertTrue(sql.contains("group by") && sql.contains("count("), sql);
            if (expectsWhere) {
                assertTrue(sql.contains("where"), sql);
            }
        }
    }

    private JsonNode fetchSummary(AuthHttpClient client) throws Exception {
        var response = client.get(TICKETS + "/summary");
        assertEquals(200, response.statusCode(), response::body);
        return client.json(response);
    }

    private void assertCounts(JsonNode body, int open, int inProgress, int resolved, int closed, int total) {
        assertEquals(open, body.path("open").asInt());
        assertEquals(inProgress, body.path("inProgress").asInt());
        assertEquals(resolved, body.path("resolved").asInt());
        assertEquals(closed, body.path("closed").asInt());
        assertEquals(total, body.path("total").asInt());
    }

    private void insert(Account owner, Account assignee, String status, String title) {
        jdbc.update("""
                INSERT INTO tickets (id, requester_id, assignee_id, category_id, title, description, priority, status,
                    version, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 'MEDIUM', ?, 0, ?, ?)
                """, UUID.randomUUID(), owner.id(), assignee == null ? null : assignee.id(), CATEGORY, title,
                DESCRIPTION, status, BASE_TIME, BASE_TIME);
    }
}

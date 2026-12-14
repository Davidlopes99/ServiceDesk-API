package br.com.davidlopes.servicedesk;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;

import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=5")
@Import({PostgresIntegrationTest.ContainerDatabase.class, TicketTransitionIT.CaptureConfiguration.class})
@ActiveProfiles("local")
class TicketTransitionIT extends TicketHttpTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class CaptureConfiguration {
        @Bean
        AssignmentSqlCapture raceCapture(ObjectProvider<JdbcTemplate> jdbc) {
            return new AssignmentSqlCapture(jdbc);
        }

        @Bean
        HibernatePropertiesCustomizer transitionCaptureSettings(AssignmentSqlCapture race) {
            TicketListSqlCapture statements = new TicketListSqlCapture();
            return properties -> properties.put("hibernate.session_factory.statement_inspector",
                    (StatementInspector) sql -> race.inspect(statements.inspect(sql)));
        }
    }

    @Autowired TransactionTemplate transaction;
    @Autowired AssignmentSqlCapture raceCapture;

    @Test
    void completesTheWorkflowAndReadsHistoryWithLimitedQueriesAndVisibility() throws Exception {
        Account requester = account("REQUESTER");
        Account technician = account("TECHNICIAN");
        try (var owner = browser(); var tech = browser(); var admin = browser(); var otherOwner = browser();
                var otherTech = browser(); var anonymous = browser()) {
            UUID id = openAs(owner, requester);
            UUID other = openAs(otherOwner, account("REQUESTER"));
            login(tech, technician);
            login(otherTech, account("TECHNICIAN"));
            login(admin, account("ADMIN"));
            assertEquals(200, otherTech.get(history(id)).statusCode());
            assign(tech, id);
            assertStatus(change(tech, id, "RESOLVED"), "RESOLVED", technician);
            assertEquals("RESOLVED", owner.json(owner.get(TICKETS + "/" + id)).path("status").asText());
            assertStatus(change(owner, id, "CLOSED"), "CLOSED", technician);
            assertEquals("CLOSED", tech.json(tech.get(TICKETS + "/" + id)).path("status").asText());
            problem(otherTech.get(TICKETS + "/" + id), 404, "NOT_FOUND");
            assertEquals(1, tech.json(tech.get(TICKETS + "?status=CLOSED")).path("totalItems").asInt());
            assertEquals(0, otherTech.json(otherTech.get(TICKETS + "?status=CLOSED")).path("totalItems").asInt());
            problem(change(owner, id, "CLOSED"), 409, "TICKET_STATE_CONFLICT");
            problem(change(admin, id, "RESOLVED"), 409, "TICKET_STATE_CONFLICT");

            TicketListSqlCapture.clear();
            var firstPage = owner.get(history(id) + "?size=2");
            var statements = TicketListSqlCapture.queries();
            assertEquals(4, statements.size(), statements.toString());
            assertTrue(statements.get(0).contains("from tickets ") && statements.get(0).contains("requester_id=?"));
            assertTrue(statements.get(1).contains("from ticket_events ") && statements.get(1).contains("ticket_id=?")
                    && statements.get(1).contains("order by") && statements.get(1).contains(".id"));
            assertTrue(statements.get(2).contains("count(") && statements.get(2).contains("ticket_id=?"));
            assertTrue(statements.get(3).contains("display_name") && !statements.get(3).contains("email")
                    && !statements.get(3).contains("password"));
            if (Boolean.getBoolean("servicedesk.e6.printSql")) {
                statements.forEach(sql -> System.out.println("E6 HISTORY SQL: " + sql));
            }
            JsonNode first = assertPage(firstPage, 0, 2, 4, 2, "CREATED", "ASSIGNED");
            JsonNode second = assertPage(owner.get(history(id) + "?page=1&size=2"), 1, 2, 4, 2,
                    "STATUS_CHANGED", "STATUS_CHANGED");
            JsonNode all = assertPage(admin.get(history(id)), 0, 20, 4, 1,
                    "CREATED", "ASSIGNED", "STATUS_CHANGED", "STATUS_CHANGED");
            assertEquals(first.get(0), all.get(0));
            assertEquals(second.get(1), all.get(3));
            assertEvent(all.get(0), requester, null, "OPEN", null);
            assertEvent(all.get(1), technician, "OPEN", "IN_PROGRESS", technician);
            assertEvent(all.get(2), technician, "IN_PROGRESS", "RESOLVED", null);
            assertEvent(all.get(3), requester, "RESOLVED", "CLOSED", null);
            List<Long> eventIds = all.valueStream().map(row -> row.path("id").asLong()).toList();
            assertEquals(eventIds.stream().distinct().sorted().toList(), eventIds);
            assertPage(owner.get(history(id) + "?page=2&size=2"), 2, 2, 4, 2);
            assertPage(owner.get(history(id) + "?page=200&size=50"), 200, 50, 4, 1);
            assertPage(tech.get(history(id)), 0, 20, 4, 1, "CREATED", "ASSIGNED", "STATUS_CHANGED", "STATUS_CHANGED");
            assertPage(admin.get(history(other)), 0, 20, 1, 1, "CREATED");
            assertEquals(eventIds, transaction.execute(status -> jdbc.queryForList(
                    "SELECT id FROM ticket_events WHERE ticket_id=? ORDER BY id", Long.class, id)));
            assertEquals(3L, ticket(id).get("version"));

            for (var client : List.of(otherOwner, otherTech)) {
                problem(client.get(history(id)), 404, "NOT_FOUND");
                problem(client.get(history(UUID.randomUUID())), 404, "NOT_FOUND");
            }
            problem(anonymous.get(history(id)), 401, "AUTHENTICATION_REQUIRED");
            for (String invalid : List.of("page=-1", "size=0", "size=51", "page=201&size=50",
                    "page=2147483647&size=50", "size=abc")) {
                problem(owner.get(history(id) + "?" + invalid), 400, "VALIDATION_ERROR");
            }
        }
    }

    @Test
    void administratorCanResolveAndCloseAndTheEventRecordsTheAdministrator() throws Exception {
        Account technician = account("TECHNICIAN");
        Account administrator = account("ADMIN");
        try (var owner = browser(); var tech = browser(); var admin = browser()) {
            UUID id = openAs(owner, account("REQUESTER"));
            login(tech, technician);
            login(admin, administrator);
            assign(tech, id);
            assertStatus(change(admin, id, "RESOLVED"), "RESOLVED", technician);
            assertStatus(change(admin, id, "CLOSED"), "CLOSED", technician);
            var events = admin.json(admin.get(history(id))).path("items");
            assertEvent(events.get(2), administrator, "IN_PROGRESS", "RESOLVED", null);
            assertEvent(events.get(3), administrator, "RESOLVED", "CLOSED", null);
        }
    }

    @Test
    void historyUsesIdsWhenEventTimestampsDoNotDefineTheOrder() throws Exception {
        try (var owner = browser(); var tech = browser()) {
            UUID id = openAs(owner, account("REQUESTER"));
            login(tech, account("TECHNICIAN"));
            assign(tech, id);
            assertEquals(200, change(tech, id, "RESOLVED").statusCode());
            jdbc.update("""
                    UPDATE ticket_events
                    SET created_at = CASE WHEN kind='CREATED' THEN timestamptz '2026-12-13 12:00:01+00'
                                          ELSE timestamptz '2026-12-13 12:00:00+00' END
                    WHERE ticket_id=?
                    """, id);
            List<Long> order = jdbc.queryForList(
                    "SELECT id FROM ticket_events WHERE ticket_id=? ORDER BY id", Long.class, id);
            JsonNode first = assertPage(owner.get(history(id) + "?size=2"), 0, 2, 3, 2, "CREATED", "ASSIGNED");
            JsonNode last = assertPage(owner.get(history(id) + "?size=2&page=1"), 1, 2, 3, 2, "STATUS_CHANGED");
            assertEquals(order, List.of(first.get(0).path("id").asLong(), first.get(1).path("id").asLong(),
                    last.get(0).path("id").asLong()));
            assertEquals(first.get(1).path("createdAt"), last.get(0).path("createdAt"));
        }
    }

    @Test
    void distinguishesForbiddenActionsInvisibleResourcesInvalidInputAndInvalidState() throws Exception {
        try (var owner = browser(); var tech = browser(); var admin = browser(); var other = browser();
                var otherOwner = browser(); var anonymous = browser()) {
            UUID id = openAs(owner, account("REQUESTER"));
            login(tech, account("TECHNICIAN"));
            login(admin, account("ADMIN"));
            login(other, account("TECHNICIAN"));
            login(otherOwner, account("REQUESTER"));
            problem(anonymous.post(transition(id), JSON, body("RESOLVED"), null), 401, "AUTHENTICATION_REQUIRED");
            problem(tech.post(transition(id), JSON, body("RESOLVED"), null), 403, "INVALID_CSRF_TOKEN");
            var csrf = tech.csrf();
            problem(tech.post(transition(id), JSON, body("RESOLVED"), new AuthHttpClient.Csrf(csrf.header(), "bad")),
                    403, "INVALID_CSRF_TOKEN");
            problem(tech.post(transition(id), "text/plain", body("RESOLVED"), csrf), 415, "UNSUPPORTED_MEDIA_TYPE");
            for (String invalid : List.of("", "null", "[]", "{", "{}", "{\"targetStatus\":null}",
                    "{\"targetStatus\":0}", body("OPEN"), body("IN_PROGRESS"),
                    "{\"targetStatus\":\"RESOLVED\",\"actorId\":\"client\"}",
                    "{\"targetStatus\":\"CLOSED\",\"version\":1}")) {
                problem(tech.post(transition(id), JSON, invalid, csrf), 400, "VALIDATION_ERROR");
            }
            problem(change(tech, id, "RESOLVED"), 403, "ACCESS_DENIED");
            problem(change(admin, id, "RESOLVED"), 409, "TICKET_STATE_CONFLICT");
            problem(change(admin, id, "CLOSED"), 409, "TICKET_STATE_CONFLICT");
            assign(tech, id);
            problem(change(owner, id, "RESOLVED"), 403, "ACCESS_DENIED");
            problem(change(tech, id, "CLOSED"), 403, "ACCESS_DENIED");
            problem(change(owner, id, "CLOSED"), 409, "TICKET_STATE_CONFLICT");
            problem(change(other, id, "RESOLVED"), 404, "NOT_FOUND");
            problem(change(otherOwner, id, "CLOSED"), 404, "NOT_FOUND");
            problem(change(admin, UUID.randomUUID(), "RESOLVED"), 404, "NOT_FOUND");
            assertEquals(200, change(tech, id, "RESOLVED").statusCode());
            problem(change(tech, id, "RESOLVED"), 409, "TICKET_STATE_CONFLICT");
            problem(change(tech, id, "CLOSED"), 403, "ACCESS_DENIED");
            assertEquals(2L, ticket(id).get("version"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"RESOLVED", "RESOLVED", "CLOSED", "CLOSED"})
    void twoAuthorizedOperationsOnTheSameVersionCommitOnlyOneEvent(String target) throws Exception {
        Account requester = account("REQUESTER");
        Account technician = account("TECHNICIAN");
        Account administrator = account("ADMIN");
        boolean closing = target.equals("CLOSED");
        try (var owner = browser(); var tech = browser(); var admin = browser();
                var workers = Executors.newFixedThreadPool(2)) {
            UUID id = openAs(owner, requester);
            login(tech, technician);
            login(admin, administrator);
            assign(tech, id);
            if (closing) {
                assertEquals(200, change(tech, id, "RESOLVED").statusCode());
            }
            var actor = closing ? owner : tech;
            var firstToken = actor.csrf();
            var secondToken = admin.csrf();
            var race = raceCapture.start(id);
            HttpResponse<String> first;
            HttpResponse<String> second;
            try {
                var a = workers.submit(() -> actor.post(transition(id), JSON, body(target), firstToken));
                var b = workers.submit(() -> admin.post(transition(id), JSON, body(target), secondToken));
                first = a.get(20, TimeUnit.SECONDS);
                second = b.get(20, TimeUnit.SECONDS);
            } finally {
                raceCapture.stop();
            }
            long initialVersion = closing ? 2 : 1;
            String initial = closing ? "RESOLVED" : "IN_PROGRESS";
            assertEquals(2, race.observations().size());
            assertTrue(race.observations().stream().allMatch(it -> it.status().equals(initial)
                    && it.version() == initialVersion && it.isolation().equals("read committed")));
            assertEquals(2, race.observations().stream().map(AssignmentSqlCapture.Observation::transactionId)
                    .distinct().count());
            assertEquals(List.of(200, 409), List.of(first.statusCode(), second.statusCode()).stream().sorted().toList());
            boolean firstWon = first.statusCode() == 200;
            assertStatus(firstWon ? first : second, target, technician);
            problem(firstWon ? second : first, 409, "TICKET_VERSION_CONFLICT");
            Account winner = firstWon ? (closing ? requester : technician) : administrator;
            transaction.executeWithoutResult(state -> {
                var ticket = ticket(id);
                assertEquals(initialVersion + 1, ticket.get("version"));
                assertEquals(target, ticket.get("status"));
                assertEquals(technician.id(), ticket.get("assignee_id"));
                assertEquals(requester.id(), ticket.get("requester_id"));
                var event = jdbc.queryForMap("""
                        SELECT * FROM ticket_events WHERE ticket_id=? AND kind='STATUS_CHANGED' AND to_status=?
                        """, id, target);
                assertEquals(winner.id(), event.get("actor_id"));
                assertEquals(initial, event.get("from_status"));
                assertNull(event.get("assignee_id"));
                assertEquals(ticket.get("updated_at"), event.get("created_at"));
                assertEquals(closing ? 4 : 3, storedEvents(id).size());
            });
            var statements = raceCapture.statements();
            assertEquals(2, statements.stream().filter(sql -> sql.startsWith("update tickets set ")
                    && sql.contains("where id=? and version=?")).count());
            assertEquals(1, statements.stream().filter(sql -> sql.startsWith("insert into ticket_events")).count());
            if (Boolean.getBoolean("servicedesk.e6.printSql")) {
                statements.stream().distinct().filter(sql -> sql.contains("tickets ") || sql.contains("ticket_events"))
                        .forEach(sql -> System.out.println("E6 SQL: " + sql));
                System.out.printf("E6 race: %s %s/v%d, 200+409, committed v%d, one target event%n",
                        target, initial, initialVersion, initialVersion + 1);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"RESOLVED", "CLOSED"})
    void rollsBackStateVersionTimeAndHistoryAfterTheTransitionEventFails(String target) throws Exception {
        try (var owner = browser(); var tech = browser()) {
            UUID id = openAs(owner, account("REQUESTER"));
            login(tech, account("TECHNICIAN"));
            assign(tech, id);
            if (target.equals("CLOSED")) {
                assertEquals(200, change(tech, id, "RESOLVED").statusCode());
            }
            var before = ticket(id);
            var events = storedEvents(id);
            jdbc.execute("CREATE SEQUENCE e6_event_witness");
            try {
                jdbc.execute("""
                        CREATE FUNCTION e6_reject_transition() RETURNS trigger LANGUAGE plpgsql AS $$
                        BEGIN
                            IF EXISTS (SELECT 1 FROM tickets WHERE id=NEW.ticket_id AND status=NEW.to_status
                               AND updated_at=NEW.created_at AND assignee_id IS NOT NULL
                               AND version=CASE WHEN NEW.to_status='RESOLVED' THEN 2 ELSE 3 END) THEN
                                PERFORM nextval('e6_event_witness');
                            END IF;
                            RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='E6 transition fixture';
                        END;
                        $$
                        """);
                jdbc.execute("""
                        CREATE TRIGGER e6_reject_transition BEFORE INSERT ON ticket_events
                        FOR EACH ROW WHEN (NEW.kind='STATUS_CHANGED') EXECUTE FUNCTION e6_reject_transition()
                        """);
                problem(change(target.equals("RESOLVED") ? tech : owner, id, target), 500, "INTERNAL_ERROR");
                transaction.executeWithoutResult(status -> {
                    assertTrue(jdbc.queryForObject("SELECT is_called FROM e6_event_witness", Boolean.class));
                    assertEquals(before, ticket(id));
                    assertEquals(events, storedEvents(id));
                });
                if (Boolean.getBoolean("servicedesk.e6.printSql")) {
                    System.out.printf("E6 rollback: rejected %s after UPDATE; preserved %s/v%s and %d events%n",
                            target, before.get("status"), before.get("version"), events.size());
                }
            } finally {
                jdbc.execute("DROP TRIGGER IF EXISTS e6_reject_transition ON ticket_events");
                jdbc.execute("DROP FUNCTION IF EXISTS e6_reject_transition()");
                jdbc.execute("DROP SEQUENCE e6_event_witness");
            }
        }
    }

    private UUID openAs(AuthHttpClient client, Account owner) throws Exception {
        login(client, owner);
        var created = open(client, request());
        assertEquals(201, created.statusCode());
        return UUID.fromString(client.json(created).path("id").asText());
    }

    private void assign(AuthHttpClient tech, UUID id) throws Exception {
        assertEquals(200, tech.post(TICKETS + "/" + id + "/assignments", JSON, "{}", tech.csrf()).statusCode());
    }

    private HttpResponse<String> change(AuthHttpClient client, UUID id, String target) throws Exception {
        return client.post(transition(id), JSON, body(target), client.csrf());
    }

    private String body(String target) {
        return mapper.writeValueAsString(Map.of("targetStatus", target));
    }

    private String transition(UUID id) {
        return TICKETS + "/" + id + "/transitions";
    }

    private String history(UUID id) {
        return TICKETS + "/" + id + "/history";
    }

    private Map<String, Object> ticket(UUID id) {
        return jdbc.queryForMap("SELECT * FROM tickets WHERE id=?", id);
    }

    private List<Map<String, Object>> storedEvents(UUID id) {
        return jdbc.queryForList("SELECT * FROM ticket_events WHERE ticket_id=? ORDER BY id", id);
    }

    private void assertStatus(HttpResponse<String> response, String status, Account assignee) {
        assertEquals(200, response.statusCode(), response.body());
        var detail = mapper.readTree(response.body());
        assertEquals(status, detail.path("status").asText());
        assertEquals(assignee.id().toString(), detail.path("assignee").path("id").asText());
    }

    private JsonNode assertPage(HttpResponse<String> response, int page, int size, int total, int pages,
            String... kinds) {
        assertEquals(200, response.statusCode(), response.body());
        var result = mapper.readTree(response.body());
        assertEquals(page, result.path("page").asInt());
        assertEquals(size, result.path("size").asInt());
        assertEquals(total, result.path("totalItems").asInt());
        assertEquals(pages, result.path("totalPages").asInt());
        var items = result.path("items");
        assertEquals(List.of(kinds), items.valueStream().map(row -> row.path("kind").asText()).toList());
        return items;
    }

    private void assertEvent(JsonNode event, Account actor, String from, String to, Account assignee) {
        assertEquals(7, event.size());
        assertTrue(event.path("id").asLong() > 0);
        assertTrue(event.path("createdAt").isString());
        assertEquals(2, event.path("actor").size());
        assertEquals(actor.id().toString(), event.path("actor").path("id").asText());
        assertEquals(to, event.path("toStatus").asText());
        if (from == null) {
            assertTrue(event.path("fromStatus").isNull());
        } else {
            assertEquals(from, event.path("fromStatus").asText());
        }
        if (assignee == null) {
            assertTrue(event.path("assignee").isNull());
        } else {
            assertEquals(2, event.path("assignee").size());
            assertEquals(assignee.id().toString(), event.path("assignee").path("id").asText());
        }
    }
}

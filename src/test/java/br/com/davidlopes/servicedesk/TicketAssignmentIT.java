package br.com.davidlopes.servicedesk;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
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

import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=5")
@Import({PostgresIntegrationTest.ContainerDatabase.class, TicketAssignmentIT.CaptureConfiguration.class})
@ActiveProfiles("local")
class TicketAssignmentIT extends TicketHttpTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class CaptureConfiguration {
        @Bean
        AssignmentSqlCapture assignmentSqlCapture(ObjectProvider<JdbcTemplate> jdbc) {
            return new AssignmentSqlCapture(jdbc);
        }

        @Bean
        HibernatePropertiesCustomizer assignmentCaptureSettings(AssignmentSqlCapture capture) {
            return properties -> properties.put("hibernate.session_factory.statement_inspector", capture);
        }
    }

    @Autowired TransactionTemplate transaction;
    @Autowired AssignmentSqlCapture capture;

    @Test
    void technicianAssignsToSelfAndThePreviousQueueBecomesPrivate() throws Exception {
        Account owner = account("REQUESTER");
        Account technician = account("TECHNICIAN");
        try (var requester = browser(); var winner = browser(); var other = browser(); var admin = browser()) {
            UUID id = openAs(requester, owner);
            login(winner, technician);
            login(other, account("TECHNICIAN"));
            login(admin, account("ADMIN"));
            assertVisible(other, id);
            var result = assign(winner, id, "{}");
            assertSuccess(result, technician);
            verifyCommitted(id, owner, technician, technician);
            assertVisible(winner, id);
            assertVisible(requester, id);
            assertVisible(admin, id);
            assertHidden(other, id);
            problem(assign(other, id, "{}"), 404, "NOT_FOUND");
            problem(assign(winner, id, "{}"), 409, "TICKET_STATE_CONFLICT");
            problem(assign(admin, id, target(technician)), 409, "TICKET_STATE_CONFLICT");
            verifyCommitted(id, owner, technician, technician);
        }
    }

    @Test
    void administratorCanAssignAndTheEventSeparatesActorFromAssignee() throws Exception {
        Account owner = account("REQUESTER");
        Account adminAccount = account("ADMIN");
        Account technician = account("TECHNICIAN");
        try (var requester = browser(); var admin = browser(); var assignee = browser()) {
            UUID id = openAs(requester, owner);
            login(admin, adminAccount);
            login(assignee, technician);
            assertSuccess(assign(admin, id, target(technician)), technician);
            verifyCommitted(id, owner, adminAccount, technician);
            assertVisible(assignee, id);
        }
    }

    @Test
    void verifiesInputAuthorizationAndErrorPrecedence() throws Exception {
        Account owner = account("REQUESTER");
        Account technician = account("TECHNICIAN");
        Account adminAccount = account("ADMIN");
        try (var requester = browser(); var admin = browser(); var tech = browser(); var anonymous = browser()) {
            UUID id = openAs(requester, owner);
            UUID hidden = openAs(anonymous, account("REQUESTER"));
            login(admin, adminAccount);
            login(tech, technician);
            try (var stranger = browser()) {
                problem(stranger.post(path(id), JSON, "{}", null), 401, "AUTHENTICATION_REQUIRED");
            }
            problem(assign(requester, id, "{}"), 403, "ACCESS_DENIED");
            problem(assign(requester, hidden, "{}"), 404, "NOT_FOUND");
            problem(tech.post(path(id), JSON, "{}", null), 403, "INVALID_CSRF_TOKEN");
            var csrf = tech.csrf();
            problem(tech.post(path(id), JSON, "{}", new AuthHttpClient.Csrf(csrf.header(), "incorrect")),
                    403, "INVALID_CSRF_TOKEN");
            problem(tech.post(path(id), "text/plain", "{}", csrf), 415, "UNSUPPORTED_MEDIA_TYPE");
            problem(assign(tech, UUID.randomUUID(), "{}"), 404, "NOT_FOUND");
            problem(assign(tech, id, target(technician)), 400, "VALIDATION_ERROR");
            problem(assign(tech, id, target(account("TECHNICIAN"))), 400, "VALIDATION_ERROR");
            for (String invalid : List.of("", "null", "[]", "{", "{\"unknown\":true}",
                    "{\"assigneeId\":null}", "{\"assigneeId\":\"invalid\"}", "{\"assigneeId\":1}")) {
                problem(assign(tech, id, invalid), 400, "VALIDATION_ERROR");
            }
            problem(assign(admin, id, "{}"), 400, "VALIDATION_ERROR");
            problem(assign(admin, id, target(owner)), 400, "VALIDATION_ERROR");
            problem(assign(admin, id, target(adminAccount)), 400, "VALIDATION_ERROR");
            problem(assign(admin, id, "{\"assigneeId\":\"" + UUID.randomUUID() + "\"}"), 404, "NOT_FOUND");
            assertUnchanged(id, owner);
        }
    }

    @RepeatedTest(5)
    void twoTechniciansSeeTheSameVersionAndExactlyOneCommitWins() throws Exception {
        Account owner = account("REQUESTER");
        Account technicianA = account("TECHNICIAN");
        Account technicianB = account("TECHNICIAN");
        try (var requester = browser(); var a = browser(); var b = browser();
                var workers = Executors.newFixedThreadPool(2)) {
            UUID id = openAs(requester, owner);
            login(a, technicianA);
            login(b, technicianB);
            var csrfA = a.csrf();
            var csrfB = b.csrf();
            var race = capture.start(id);
            HttpResponse<String> resultA;
            HttpResponse<String> resultB;
            try {
                var first = workers.submit(() -> a.post(path(id), JSON, "{}", csrfA));
                var second = workers.submit(() -> b.post(path(id), JSON, "{}", csrfB));
                resultA = first.get(20, TimeUnit.SECONDS);
                resultB = second.get(20, TimeUnit.SECONDS);
            } finally {
                capture.stop();
            }

            assertEquals(2, race.observations().size());
            assertTrue(race.observations().stream().allMatch(observation -> observation.status().equals("OPEN")
                    && observation.version() == 0 && observation.isolation().equals("read committed")));
            assertEquals(2, race.observations().stream().map(AssignmentSqlCapture.Observation::transactionId)
                    .distinct().count());
            assertEquals(List.of(200, 409), List.of(resultA.statusCode(), resultB.statusCode()).stream().sorted().toList());
            boolean aWon = resultA.statusCode() == 200;
            Account winner = aWon ? technicianA : technicianB;
            var conflict = aWon ? resultB : resultA;
            assertSuccess(aWon ? resultA : resultB, winner);
            problem(conflict, 409, "TICKET_VERSION_CONFLICT");
            assertEquals("urn:servicedesk:problem:ticket-conflict", mapper.readTree(conflict.body()).path("type").asText());
            assertFalse(conflict.body().contains(winner.id().toString()));
            verifyCommitted(id, owner, winner, winner);
            assertHidden(aWon ? b : a, id);
            problem(assign(aWon ? b : a, id, "{}"), 404, "NOT_FOUND");

            var sql = capture.statements();
            var updates = sql.stream().filter(query -> query.startsWith("update tickets set ")).toList();
            assertEquals(2, updates.size());
            assertTrue(updates.stream().allMatch(query -> query.contains("where id=? and version=?")));
            assertEquals(1, sql.stream().filter(query -> query.startsWith("insert into ticket_events")).count());
            assertEquals(2, sql.stream().filter(query -> query.startsWith("select ") && query.contains("from tickets ")
                    && query.contains("assignee_id")).count());
            if (Boolean.getBoolean("servicedesk.e5.printSql")) {
                sql.stream().distinct().filter(query -> query.contains("tickets ") || query.contains("ticket_events"))
                        .forEach(query -> System.out.println("E5 SQL: " + query));
                System.out.println("E5 race: 200+409, observed OPEN/v0 twice, committed IN_PROGRESS/v1, ASSIGNED=1");
            }
        }
    }

    @Test
    void rollsBackTheVersionedUpdateWhenPostgresRejectsTheAssignedEvent() throws Exception {
        Account owner = account("REQUESTER");
        Account technician = account("TECHNICIAN");
        jdbc.execute("CREATE SEQUENCE e5_assignment_witness");
        try {
            jdbc.execute("""
                    CREATE FUNCTION e5_reject_assignment() RETURNS trigger LANGUAGE plpgsql AS $$
                    BEGIN
                        IF EXISTS (SELECT 1 FROM tickets WHERE id = NEW.ticket_id AND status = 'IN_PROGRESS'
                            AND assignee_id = NEW.assignee_id AND version = 1) THEN
                            PERFORM nextval('e5_assignment_witness');
                        END IF;
                        RAISE EXCEPTION USING ERRCODE = '23514', MESSAGE = 'E5 assignment fixture';
                    END;
                    $$
                    """);
            jdbc.execute("""
                    CREATE TRIGGER e5_reject_assignment BEFORE INSERT ON ticket_events
                    FOR EACH ROW WHEN (NEW.kind = 'ASSIGNED') EXECUTE FUNCTION e5_reject_assignment()
                    """);
            try (var requester = browser(); var tech = browser()) {
                UUID id = openAs(requester, owner);
                login(tech, technician);
                problem(assign(tech, id, "{}"), 500, "INTERNAL_ERROR");
                boolean witnessed = transaction.execute(state ->
                        jdbc.queryForObject("SELECT is_called FROM e5_assignment_witness", Boolean.class));
                assertTrue(witnessed);
                assertUnchanged(id, owner);
                assertVisible(tech, id);
                if (Boolean.getBoolean("servicedesk.e5.printSql")) {
                    System.out.println("E5 rollback: trigger saw IN_PROGRESS/v1; committed OPEN/v0, ASSIGNED=0");
                }
            }
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS e5_reject_assignment ON ticket_events");
            jdbc.execute("DROP FUNCTION IF EXISTS e5_reject_assignment()");
            jdbc.execute("DROP SEQUENCE e5_assignment_witness");
        }
    }

    private UUID openAs(AuthHttpClient client, Account owner) throws Exception {
        login(client, owner);
        var result = open(client, request());
        assertEquals(201, result.statusCode());
        return UUID.fromString(client.json(result).path("id").asText());
    }

    private String path(UUID id) {
        return TICKETS + "/" + id + "/assignments";
    }

    private String target(Account assignee) {
        return "{\"assigneeId\":\"" + assignee.id() + "\"}";
    }

    private HttpResponse<String> assign(AuthHttpClient browser, UUID id, String body) throws Exception {
        return browser.post(path(id), JSON, body, browser.csrf());
    }

    private void assertSuccess(HttpResponse<String> response, Account assignee) {
        assertEquals(200, response.statusCode());
        var detail = mapper.readTree(response.body());
        assertEquals("IN_PROGRESS", detail.path("status").asText());
        assertEquals(assignee.id().toString(), detail.path("assignee").path("id").asText());
        assertEquals(DESCRIPTION, detail.path("description").asText());
    }

    private void assertVisible(AuthHttpClient browser, UUID id) throws Exception {
        var detail = browser.get(TICKETS + "/" + id);
        assertEquals(200, detail.statusCode());
        var page = browser.get(TICKETS + "?q=Acesso");
        assertEquals(200, page.statusCode());
        assertTrue(browser.json(page).path("items").valueStream()
                .anyMatch(item -> id.toString().equals(item.path("id").asText())));
    }

    private void assertHidden(AuthHttpClient browser, UUID id) throws Exception {
        problem(browser.get(TICKETS + "/" + id), 404, "NOT_FOUND");
        var page = browser.get(TICKETS + "?q=Acesso");
        assertEquals(200, page.statusCode());
        assertEquals(0, browser.json(page).path("totalItems").asInt());
    }

    private void verifyCommitted(UUID id, Account owner, Account actor, Account assignee) {
        transaction.executeWithoutResult(state -> {
            var ticket = jdbc.queryForMap("SELECT * FROM tickets WHERE id = ?", id);
            assertEquals(owner.id(), ticket.get("requester_id"));
            assertEquals(assignee.id(), ticket.get("assignee_id"));
            assertEquals(CATEGORY, ticket.get("category_id"));
            assertEquals("Acesso ao ambiente", ticket.get("title"));
            assertEquals(DESCRIPTION, ticket.get("description"));
            assertEquals("HIGH", ticket.get("priority"));
            assertEquals("IN_PROGRESS", ticket.get("status"));
            assertEquals(1L, ticket.get("version"));
            var event = jdbc.queryForMap("""
                    SELECT actor_id, assignee_id, from_status, to_status, created_at FROM ticket_events
                    WHERE ticket_id = ? AND kind = 'ASSIGNED'
                    """, id);
            assertEquals(actor.id(), event.get("actor_id"));
            assertEquals(assignee.id(), event.get("assignee_id"));
            assertEquals("OPEN", event.get("from_status"));
            assertEquals("IN_PROGRESS", event.get("to_status"));
            assertEquals(ticket.get("updated_at"), event.get("created_at"));
            assertEquals(List.of("CREATED", "ASSIGNED"), eventKinds(id));
        });
    }

    private void assertUnchanged(UUID id, Account owner) {
        transaction.executeWithoutResult(state -> {
            var ticket = jdbc.queryForMap("SELECT * FROM tickets WHERE id = ?", id);
            assertEquals(owner.id(), ticket.get("requester_id"));
            assertEquals("OPEN", ticket.get("status"));
            assertNull(ticket.get("assignee_id"));
            assertEquals(0L, ticket.get("version"));
            assertEquals(ticket.get("created_at"), ticket.get("updated_at"));
            assertEquals(List.of("CREATED"), eventKinds(id));
        });
    }

    private List<String> eventKinds(UUID id) {
        return jdbc.queryForList("SELECT kind FROM ticket_events WHERE ticket_id = ? ORDER BY id", String.class, id);
    }
}

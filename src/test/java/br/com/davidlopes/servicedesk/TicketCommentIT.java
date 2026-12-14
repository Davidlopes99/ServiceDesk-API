package br.com.davidlopes.servicedesk;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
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
@Import({PostgresIntegrationTest.ContainerDatabase.class, TicketCommentIT.CaptureConfiguration.class})
@ActiveProfiles("local")
class TicketCommentIT extends TicketHttpTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class CaptureConfiguration {
        @Bean
        CommentSqlCapture commentCapture(ObjectProvider<JdbcTemplate> jdbc) {
            return new CommentSqlCapture(jdbc);
        }

        @Bean
        HibernatePropertiesCustomizer commentCaptureSettings(CommentSqlCapture capture) {
            return settings -> settings.put("hibernate.session_factory.statement_inspector", capture);
        }
    }

    private final List<UUID> fixtures = new ArrayList<>();
    @Autowired CommentSqlCapture capture;
    @Autowired TransactionTemplate transaction;

    @AfterEach
    void removeCommentFixtures() {
        capture.stop();
        fixtures.forEach(id -> {
            jdbc.update("DELETE FROM ticket_events WHERE ticket_id=?", id);
            jdbc.update("DELETE FROM comments WHERE ticket_id=?", id);
        });
    }

    @Test
    void createsAndPagesCommentsWithServerDefinedIdentityAndCompatibleHistory() throws Exception {
        Account requester = account("REQUESTER");
        Account technician = account("TECHNICIAN");
        Account administrator = account("ADMIN");
        try (var owner = browser(); var tech = browser(); var admin = browser(); var other = browser()) {
            UUID id = openAs(owner, requester);
            UUID unrelated = openAs(other, account("REQUESTER"));
            login(tech, technician);
            login(admin, administrator);
            var first = assertCreated(comment(owner, id, " \nX \t"), requester, "X");
            assertEquals(1L, ticket(id).get("version"));
            assign(tech, id);
            var next = assertCreated(comment(tech, id, " <b>texto</b> "), technician, "<b>texto</b>");
            assertEquals(200, resolve(tech, id).statusCode());
            String maximum = "é".repeat(2000);
            var last = assertCreated(comment(admin, id, maximum), administrator, maximum);
            assertCreated(comment(other, unrelated, "Outro chamado"), null, "Outro chamado");
            assertEquals(5L, ticket(id).get("version"));
            assertEquals("RESOLVED", ticket(id).get("status"));

            // Make one timestamp tie and reverse one earlier in the database to verify both sort keys.
            jdbc.update("UPDATE comments SET created_at=timestamptz '2026-12-13 12:00:00+00' WHERE ticket_id=?", id);
            jdbc.update("UPDATE comments SET created_at=timestamptz '2026-12-13 12:00:01+00' WHERE id=?",
                    UUID.fromString(first.path("id").asText()));
            var expectedIds = jdbc.queryForList("SELECT id FROM comments WHERE ticket_id=? ORDER BY created_at,id",
                    UUID.class, id).stream().map(UUID::toString).toList();
            capture.clear();
            var firstPage = owner.get(path(id) + "?size=2");
            var statements = capture.statements();
            assertEquals(4, statements.size(), statements.toString());
            assertTrue(statements.get(0).contains("from tickets") && statements.get(0).contains("requester_id=?"));
            assertTrue(statements.get(1).contains("from comments") && statements.get(1).contains("ticket_id=?"));
            assertTrue(statements.get(1).contains("order by c1_0.created_at,c1_0.id"));
            assertTrue(statements.get(2).contains("count(") && statements.get(2).contains("ticket_id=?"));
            assertTrue(statements.get(3).contains("display_name") && !statements.get(3).contains("email")
                    && !statements.get(3).contains("password"));
            if (Boolean.getBoolean("servicedesk.e7.printSql")) {
                statements.forEach(sql -> System.out.println("E7 list SQL: " + sql));
            }
            var page0 = page(firstPage, 0, 2, 3, 2, 2);
            var page1 = page(owner.get(path(id) + "?page=1&size=2"), 1, 2, 3, 2, 1);
            assertEquals(expectedIds, List.of(page0.get(0).path("id").asText(), page0.get(1).path("id").asText(),
                    page1.get(0).path("id").asText()));
            page(owner.get(path(id) + "?page=2&size=2"), 2, 2, 3, 2, 0);
            page(owner.get(path(id) + "?page=200&size=50"), 200, 50, 3, 1, 0);
            page(tech.get(path(id)), 0, 20, 3, 1, 3);
            page(admin.get(path(unrelated)), 0, 20, 1, 1, 1);
            problem(other.get(path(id)), 404, "NOT_FOUND");
            problem(tech.get(path(unrelated) + "?page=201&size=50"), 400, "VALIDATION_ERROR");
            problem(tech.get(path(id) + "?size=0"), 400, "VALIDATION_ERROR");
            problem(tech.get(path(id) + "?page=-1"), 400, "VALIDATION_ERROR");

            var history = admin.json(admin.get(history(id))).path("items");
            assertEquals(List.of("CREATED", "COMMENT_ADDED", "ASSIGNED", "COMMENT_ADDED", "STATUS_CHANGED", "COMMENT_ADDED"),
                    history.valueStream().map(event -> event.path("kind").asText()).toList());
            assertFalse(history.get(0).has("commentId"));
            assertFalse(history.get(2).has("commentId"));
            assertFalse(history.get(4).has("commentId"));
            assertEvent(history.get(1), first);
            assertEvent(history.get(3), next);
            assertEvent(history.get(5), last);
            assertEquals(3L, count("comments", id));
        }
    }

    @Test
    void enforcesPermissionsInputAndCsrf() throws Exception {
        try (var owner = browser(); var tech = browser(); var excluded = browser(); var other = browser();
                var anonymous = browser()) {
            UUID id = openAs(owner, account("REQUESTER"));
            login(tech, account("TECHNICIAN"));
            login(excluded, account("TECHNICIAN"));
            login(other, account("REQUESTER"));
            problem(anonymous.post(path(id), JSON, body("teste"), null), 401, "AUTHENTICATION_REQUIRED");
            problem(anonymous.get(path(id)), 401, "AUTHENTICATION_REQUIRED");
            problem(owner.post(path(id), JSON, body("teste"), null), 403, "INVALID_CSRF_TOKEN");
            var csrf = owner.csrf();
            problem(owner.post(path(id), JSON, body("teste"), new AuthHttpClient.Csrf(csrf.header(), "no")),
                    403, "INVALID_CSRF_TOKEN");
            problem(owner.post(path(id), "text/plain", "teste", csrf), 415, "UNSUPPORTED_MEDIA_TYPE");
            for (String invalid : List.of("", "null", "[]", "{", "{}", "{\"body\":null}", "{\"body\":1}",
                    "{\"body\":\"a\",\"authorId\":\"a\"}", "{\"body\":\"a\",\"ticketId\":\"a\"}",
                    "{\"body\":\"a\",\"createdAt\":\"a\"}", body(" \t\n"), body("x".repeat(2001)), body("a\0b"))) {
                problem(owner.post(path(id), JSON, invalid, csrf), 400, "VALIDATION_ERROR");
            }
            assertEquals(200, tech.get(path(id)).statusCode());
            problem(comment(tech, id, "Fila"), 403, "ACCESS_DENIED");
            problem(comment(other, id, "Outro solicitante"), 404, "NOT_FOUND");
            problem(comment(owner, UUID.randomUUID(), "Ausente"), 404, "NOT_FOUND");
            assign(tech, id);
            problem(excluded.get(path(id)), 404, "NOT_FOUND");
            problem(comment(excluded, id, "Outro técnico"), 404, "NOT_FOUND");
            assertEquals(200, resolve(tech, id).statusCode());
            assertEquals(200, close(owner, id).statusCode());
            problem(comment(owner, id, "Encerrado"), 409, "TICKET_STATE_CONFLICT");
            problem(comment(tech, id, "Encerrado"), 409, "TICKET_STATE_CONFLICT");
            assertEquals(0L, count("comments", id));
            assertEquals(3L, ticket(id).get("version"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true, false, true})
    void commentAndClosingCompeteForTheSameVersion(boolean commentWins) throws Exception {
        Account technician = account("TECHNICIAN");
        try (var owner = browser(); var tech = browser(); var executor = Executors.newFixedThreadPool(2)) {
            UUID id = openAs(owner, account("REQUESTER"));
            login(tech, technician);
            assign(tech, id);
            assertEquals(200, resolve(tech, id).statusCode());
            var ownerToken = owner.csrf();
            var techToken = tech.csrf();
            var race = capture.startRace(id);
            HttpResponse<String> comment;
            HttpResponse<String> closing;
            try {
                var left = executor.submit(() -> tech.post(path(id), JSON, body("Comentário concorrente"), techToken));
                var right = executor.submit(() -> owner.post(transition(id), JSON, target("CLOSED"), ownerToken));
                var commentRead = race.comment().await();
                var closeRead = race.close().await();
                assertEquals("RESOLVED", commentRead.status());
                assertEquals("RESOLVED", closeRead.status());
                assertEquals(2L, commentRead.version());
                assertEquals(2L, closeRead.version());
                assertNotEquals(commentRead.transactionId(), closeRead.transactionId());
                assertTrue(commentRead.afterBeforeCompletion(), "Incremento do comentário precisa chegar durante commit");
                assertFalse(closeRead.afterBeforeCompletion());
                if (commentWins) {
                    race.comment().release();
                    comment = left.get(15, TimeUnit.SECONDS);
                    race.close().release();
                    closing = right.get(15, TimeUnit.SECONDS);
                } else {
                    race.close().release();
                    closing = right.get(15, TimeUnit.SECONDS);
                    race.comment().release();
                    comment = left.get(15, TimeUnit.SECONDS);
                }
            } finally {
                race.comment().release();
                race.close().release();
                capture.stop();
            }
            var sql = capture.statements();
            assertTrue(sql.stream().anyMatch(query -> query.startsWith("update tickets set version=")
                    && query.contains("where id=? and version=?")), sql.toString());
            int commentInsert = indexOfSql(sql, "insert into comments");
            int eventInsert = indexOfSql(sql, "insert into ticket_events");
            int forcedUpdate = indexOfSql(sql, "update tickets set version=");
            assertTrue(commentInsert >= 0 && commentInsert < eventInsert && eventInsert < forcedUpdate,
                    sql.toString());
            if (commentWins) {
                var created = assertCreated(comment, technician, "Comentário concorrente");
                problem(closing, 409, "TICKET_VERSION_CONFLICT");
                assertCommittedRace(id, "RESOLVED", 1);
                assertEvent(owner.json(owner.get(history(id))).path("items").get(3), created);
                assertEquals("RESOLVED", owner.json(owner.get(TICKETS + "/" + id)).path("status").asText());
                assertEquals(200, close(owner, id).statusCode());
                assertEquals(4L, ticket(id).get("version"));
            } else {
                assertEquals(200, closing.statusCode());
                problem(comment, 409, "TICKET_VERSION_CONFLICT");
                assertCommittedRace(id, "CLOSED", 0);
                problem(comment(tech, id, "Nova tentativa"), 409, "TICKET_STATE_CONFLICT");
            }
            if (Boolean.getBoolean("servicedesk.e7.printSql")) {
                sql.stream().distinct().filter(query -> query.contains("tickets ") || query.contains("comments ")
                        || query.contains("ticket_events")).forEach(query -> System.out.println("E7 race SQL: " + query));
                System.out.printf("E7 race: comment=%d closing=%d; commit-stage version check reached%n",
                        comment.statusCode(), closing.statusCode());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"comments", "ticket_events"})
    void aReaderCannotSeeRowsCommittedAfterItsVisibilitySnapshot(String table) throws Exception {
        try (var owner = browser(); var previous = browser(); var assigned = browser();
                var executor = Executors.newSingleThreadExecutor()) {
            UUID id = openAs(owner, account("REQUESTER"));
            login(previous, account("TECHNICIAN"));
            login(assigned, account("TECHNICIAN"));
            String endpoint = table.equals("comments") ? path(id) : history(id);
            assertEquals(201, comment(owner, id, "Antes da atribuição").statusCode());
            var reader = capture.startReader(id, table);
            HttpResponse<String> ongoing;
            try {
                var pending = executor.submit(() -> previous.get(endpoint));
                var seen = reader.gate().await();
                assertEquals("OPEN", seen.status());
                assertEquals(1L, seen.version());
                assign(assigned, id);
                assertEquals(201, comment(assigned, id, "Depois da atribuição").statusCode());
                reader.gate().release();
                ongoing = pending.get(15, TimeUnit.SECONDS);
            } finally {
                reader.gate().release();
                capture.stop();
            }
            assertEquals(200, ongoing.statusCode());
            assertEquals(table.equals("comments") ? 1 : 2, previous.json(ongoing).path("totalItems").asInt());
            assertFalse(ongoing.body().contains("Depois da atribuição"));
            problem(previous.get(endpoint), 404, "NOT_FOUND");
        }
    }

    @Test
    void rollsBackAnInsertedCommentWhenPostgresRejectsItsEvent() throws Exception {
        try (var owner = browser()) {
            UUID id = openAs(owner, account("REQUESTER"));
            var before = ticket(id);
            jdbc.execute("CREATE SEQUENCE e7_event_witness");
            try {
                jdbc.execute("""
                        CREATE FUNCTION e7_reject_event() RETURNS trigger LANGUAGE plpgsql AS $$
                        BEGIN
                            IF EXISTS (SELECT 1 FROM comments WHERE id=NEW.comment_id AND ticket_id=NEW.ticket_id
                               AND author_id=NEW.actor_id) THEN
                                PERFORM nextval('e7_event_witness');
                            END IF;
                            RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='E7 comment fixture';
                        END;
                        $$
                        """);
                jdbc.execute("""
                        CREATE TRIGGER e7_reject_event BEFORE INSERT ON ticket_events
                        FOR EACH ROW WHEN (NEW.kind='COMMENT_ADDED') EXECUTE FUNCTION e7_reject_event()
                        """);
                problem(comment(owner, id, "Precisa reverter"), 500, "INTERNAL_ERROR");
                transaction.executeWithoutResult(state -> {
                    assertTrue(jdbc.queryForObject("SELECT is_called FROM e7_event_witness", Boolean.class));
                    assertEquals(before, ticket(id));
                    assertEquals(0L, count("comments", id));
                    assertEquals(List.of("CREATED"), eventKinds(id));
                });
                if (Boolean.getBoolean("servicedesk.e7.printSql")) {
                    System.out.println("E7 rollback: event rejection saw inserted comment; preserved OPEN/v0 and CREATED");
                }
            } finally {
                jdbc.execute("DROP TRIGGER IF EXISTS e7_reject_event ON ticket_events");
                jdbc.execute("DROP FUNCTION IF EXISTS e7_reject_event()");
                jdbc.execute("DROP SEQUENCE e7_event_witness");
            }
        }
    }

    private void assertCommittedRace(UUID id, String status, int comments) {
        transaction.executeWithoutResult(state -> {
            var ticket = ticket(id);
            assertEquals(status, ticket.get("status"));
            assertEquals(3L, ticket.get("version"));
            assertEquals(comments, count("comments", id));
            assertEquals(List.of("CREATED", "ASSIGNED", "STATUS_CHANGED", comments == 1 ? "COMMENT_ADDED" : "STATUS_CHANGED"),
                    eventKinds(id));
            assertEquals(comments, jdbc.queryForObject("""
                    SELECT count(*) FROM ticket_events e JOIN comments c ON c.id=e.comment_id AND c.ticket_id=e.ticket_id
                    WHERE c.ticket_id=? AND c.author_id=e.actor_id AND c.created_at=e.created_at
                    """, Long.class, id));
        });
    }

    private List<String> eventKinds(UUID id) {
        return jdbc.queryForList("SELECT kind FROM ticket_events WHERE ticket_id=? ORDER BY id", String.class, id);
    }

    private int indexOfSql(List<String> statements, String prefix) {
        for (int index = 0; index < statements.size(); index++) {
            if (statements.get(index).startsWith(prefix)) {
                return index;
            }
        }
        return -1;
    }

    private long count(String table, UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE ticket_id=?", Long.class, id);
    }

    private Map<String, Object> ticket(UUID id) {
        return jdbc.queryForMap("SELECT * FROM tickets WHERE id=?", id);
    }

    private UUID openAs(AuthHttpClient browser, Account account) throws Exception {
        login(browser, account);
        var response = open(browser, request());
        assertEquals(201, response.statusCode());
        UUID id = UUID.fromString(browser.json(response).path("id").asText());
        fixtures.add(id);
        return id;
    }

    private void assign(AuthHttpClient browser, UUID id) throws Exception {
        assertEquals(200, browser.post(TICKETS + "/" + id + "/assignments", JSON, "{}", browser.csrf()).statusCode());
    }

    private HttpResponse<String> resolve(AuthHttpClient browser, UUID id) throws Exception {
        return browser.post(transition(id), JSON, target("RESOLVED"), browser.csrf());
    }

    private HttpResponse<String> close(AuthHttpClient browser, UUID id) throws Exception {
        return browser.post(transition(id), JSON, target("CLOSED"), browser.csrf());
    }

    private HttpResponse<String> comment(AuthHttpClient browser, UUID id, String text) throws Exception {
        return browser.post(path(id), JSON, body(text), browser.csrf());
    }

    private String path(UUID id) { return TICKETS + "/" + id + "/comments"; }
    private String history(UUID id) { return TICKETS + "/" + id + "/history"; }
    private String transition(UUID id) { return TICKETS + "/" + id + "/transitions"; }
    private String target(String status) { return mapper.writeValueAsString(Map.of("targetStatus", status)); }
    private String body(String text) { return mapper.writeValueAsString(Map.of("body", text)); }

    private JsonNode assertCreated(HttpResponse<String> response, Account author, String body) {
        assertEquals(201, response.statusCode(), response.body());
        var item = mapper.readTree(response.body());
        assertEquals(4, item.size());
        assertEquals(2, item.path("author").size());
        if (author != null) {
            assertEquals(author.id().toString(), item.path("author").path("id").asText());
        }
        assertEquals(body, item.path("body").asText());
        assertNotNull(java.time.Instant.parse(item.path("createdAt").asText()));
        assertNotNull(UUID.fromString(item.path("id").asText()));
        return item;
    }

    private void assertEvent(JsonNode event, JsonNode comment) {
        assertEquals("COMMENT_ADDED", event.path("kind").asText());
        assertEquals(comment.path("id").asText(), event.path("commentId").asText());
        assertEquals(comment.path("author"), event.path("actor"));
        var eventTime = java.time.Instant.parse(event.path("createdAt").asText());
        var time = java.time.Instant.parse(comment.path("createdAt").asText());
        assertTrue(java.time.Duration.between(eventTime, time).abs().compareTo(java.time.Duration.ofNanos(1_000)) < 0);
        assertTrue(event.path("fromStatus").isNull());
        assertTrue(event.path("toStatus").isNull());
        assertTrue(event.path("assignee").isNull());
        assertFalse(event.has("body"));
    }

    private JsonNode page(HttpResponse<String> response, int current, int size, int count, int pages, int items) {
        assertEquals(200, response.statusCode(), response.body());
        var page = mapper.readTree(response.body());
        assertEquals(current, page.path("page").asInt());
        assertEquals(size, page.path("size").asInt());
        assertEquals(count, page.path("totalItems").asInt());
        assertEquals(pages, page.path("totalPages").asInt());
        assertEquals(items, page.path("items").size());
        return page.path("items");
    }
}

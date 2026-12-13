package br.com.davidlopes.servicedesk;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles("local")
class TicketOpeningIT extends TicketHttpTest {

    @Autowired TransactionTemplate transaction;

    @Test
    void persistsTheOpenedTicketAndItsCreatedEventInTheSameCommit() throws Exception {
        Account requester = account("REQUESTER");
        try (var browser = browser()) {
            login(browser, requester);
            var created = open(browser, request());
            assertEquals(201, created.statusCode());
            var body = browser.json(created);
            UUID id = UUID.fromString(body.get("id").asText());
            assertEquals(TICKETS + "/" + id, created.headers().firstValue("Location").orElseThrow());
            assertEquals("OPEN", body.get("status").asText());
            assertEquals("HIGH", body.get("priority").asText());
            assertEquals(requester.id().toString(), body.get("requester").get("id").asText());
            assertEquals(CATEGORY.toString(), body.get("category").get("id").asText());
            assertTrue(body.get("assignee").isNull());
            assertEquals(body.get("createdAt"), body.get("updatedAt"));

            transaction.executeWithoutResult(state -> {
                var ticket = jdbc.queryForMap("""
                        SELECT requester_id, assignee_id, category_id, status, priority, version, created_at, updated_at
                        FROM tickets WHERE id = ?
                        """, id);
                assertEquals(requester.id(), ticket.get("requester_id"));
                assertNull(ticket.get("assignee_id"));
                assertEquals(CATEGORY, ticket.get("category_id"));
                assertEquals("OPEN", ticket.get("status"));
                assertEquals("HIGH", ticket.get("priority"));
                assertEquals(0L, ticket.get("version"));
                assertNotNull(ticket.get("created_at"));
                assertEquals(ticket.get("created_at"), ticket.get("updated_at"));

                var event = jdbc.queryForMap("""
                        SELECT actor_id, kind, from_status, to_status, assignee_id, created_at
                        FROM ticket_events WHERE ticket_id = ?
                        """, id);
                assertEquals(requester.id(), event.get("actor_id"));
                assertEquals("CREATED", event.get("kind"));
                assertNull(event.get("from_status"));
                assertEquals("OPEN", event.get("to_status"));
                assertNull(event.get("assignee_id"));
                assertEquals(ticket.get("created_at"), event.get("created_at"));
            });
            var read = browser.get(TICKETS + "/" + id);
            assertEquals(200, read.statusCode());
            assertEquals(id.toString(), browser.json(read).get("id").asText());
        }
    }

    @Test
    void rollsBackTheTicketWhenPostgresRejectsTheEventWrite() throws Exception {
        Account requester = account("REQUESTER");
        jdbc.execute("CREATE SEQUENCE e3_event_write_witness");
        try {
            jdbc.execute("""
                    CREATE FUNCTION e3_reject_created_event() RETURNS trigger LANGUAGE plpgsql AS $$
                    BEGIN
                        IF EXISTS (SELECT 1 FROM tickets WHERE id = NEW.ticket_id) THEN
                            PERFORM nextval('e3_event_write_witness');
                        END IF;
                        RAISE EXCEPTION USING ERRCODE = '23514', MESSAGE = 'E3 event failure fixture';
                    END;
                    $$
                    """);
            jdbc.execute("""
                    CREATE TRIGGER e3_reject_created_event BEFORE INSERT ON ticket_events
                    FOR EACH ROW WHEN (NEW.kind = 'CREATED') EXECUTE FUNCTION e3_reject_created_event()
                    """);
            try (var browser = browser()) {
                login(browser, requester);
                problem(open(browser, request()), 500, "INTERNAL_ERROR");
                transaction.executeWithoutResult(state -> {
                    // PostgreSQL does not roll back nextval. Prove that the trigger saw the ticket before rejecting the event.
                    assertTrue(jdbc.queryForObject("SELECT is_called FROM e3_event_write_witness", Boolean.class),
                            "O INSERT do evento precisa chegar ao banco após o INSERT do chamado.");
                    assertEquals(0L, countTickets(requester));
                    assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM ticket_events WHERE actor_id = ?",
                            Long.class, requester.id()));
                });
            }
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS e3_reject_created_event ON ticket_events");
            jdbc.execute("DROP FUNCTION IF EXISTS e3_reject_created_event()");
            jdbc.execute("DROP SEQUENCE e3_event_write_witness");
        }
    }
}

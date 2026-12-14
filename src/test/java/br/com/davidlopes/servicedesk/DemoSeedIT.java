package br.com.davidlopes.servicedesk;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles({"local", "demo-local"})
class DemoSeedIT extends PostgresIntegrationTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationRunner demoSeed;
    @Autowired JsonMapper mapper;
    @LocalServerPort int port;

    @DynamicPropertySource
    static void demoPassword(DynamicPropertyRegistry properties) {
        properties.add("SERVICEDESK_DEMO_PASSWORD", () -> PASSWORD);
    }

    @AfterEach
    void removeFixturesFromTheDedicatedTestSchema() {
        assertEquals("servicedesk_e1_test", jdbc.queryForObject("SELECT current_database()", String.class));
        assertEquals("servicedesk_demo", jdbc.queryForObject("SELECT current_schema()", String.class));
        jdbc.execute("DELETE FROM servicedesk_demo.ticket_events");
        jdbc.execute("DELETE FROM servicedesk_demo.comments");
        jdbc.execute("DELETE FROM servicedesk_demo.tickets");
        jdbc.execute("DELETE FROM servicedesk_demo.users");
    }

    @Test
    void seedsOnlyTheDemoSchemaAndKeepsTheSameRowsWhenRunAgain() throws Exception {
        assertEquals("servicedesk_demo", jdbc.queryForObject("SELECT current_schema()", String.class));
        assertEquals(5L, jdbc.queryForObject("SELECT count(*) FROM users", Long.class));
        assertEquals(List.of("CLOSED", "IN_PROGRESS", "OPEN", "RESOLVED"),
                jdbc.queryForList("SELECT status FROM tickets ORDER BY status", String.class));
        var events = jdbc.queryForList("SELECT kind, comment_id FROM ticket_events ORDER BY id");
        assertEquals(14, events.size());
        assertEquals(4L, jdbc.queryForObject("SELECT count(*) FROM comments", Long.class));
        demoSeed.run(new DefaultApplicationArguments());
        assertEquals(events, jdbc.queryForList("SELECT kind, comment_id FROM ticket_events ORDER BY id"));
        assertEquals(5L, jdbc.queryForObject("SELECT count(*) FROM users", Long.class));

        try (var admin = new AuthHttpClient(port, mapper)) {
            var signedIn = admin.login("administrator@servicedesk.invalid", PASSWORD, admin.csrf());
            assertEquals(204, signedIn.statusCode());
            var page = admin.get("/api/v1/tickets?q=Demo");
            assertEquals(200, page.statusCode());
            assertEquals(4, admin.json(page).path("totalItems").asInt());
        }
    }
}

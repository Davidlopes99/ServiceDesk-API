package br.com.davidlopes.servicedesk;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;

import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles("local")
class TechnicianDirectoryIT extends TicketHttpTest {
    private static final String DIRECTORY = "/api/v1/administration/technicians";

    @Test
    void requiresAdministratorBeforeQueryValidation() throws Exception {
        try (var anonymous = browser(); var requester = browser(); var tech = browser(); var admin = browser()) {
            problem(anonymous.get(DIRECTORY), 401, "AUTHENTICATION_REQUIRED");
            login(requester, account("REQUESTER"));
            login(tech, account("TECHNICIAN"));
            login(admin, account("ADMIN"));
            for (String path : List.of(DIRECTORY, DIRECTORY + "?size=0")) {
                problem(requester.get(path), 403, "ACCESS_DENIED");
                problem(tech.get(path), 403, "ACCESS_DENIED");
            }
            for (String query : List.of("page=-1", "page=x", "size=0", "size=51", "page=501&size=20",
                    "q=a", "q=" + "x".repeat(81), "q=%00")) {
                problem(admin.get(DIRECTORY + "?" + query), 400, "VALIDATION_ERROR");
            }
        }
    }

    @Test
    void searchIsLiteralAndCaseInsensitiveAndPaginationIsStableForDuplicateNames() throws Exception {
        String marker = "Directory " + UUID.randomUUID().toString().substring(0, 8);
        Account first = named("TECHNICIAN", marker + " %_! Ana");
        Account second = named("TECHNICIAN", marker + " %_! Ana");
        Account third = named("TECHNICIAN", marker + " ZZ");
        named("REQUESTER", marker + " %_! Ana");
        named("ADMIN", marker + " %_! Ana");
        try (var admin = browser()) {
            login(admin, account("ADMIN"));
            List<UUID> expected = List.of(first.id(), second.id()).stream().sorted(
                    java.util.Comparator.comparing(UUID::toString)).toList();
            for (int page = 0; page < 2; page++) {
                var response = admin.get(DIRECTORY + "?q=" + encode(marker.toUpperCase(java.util.Locale.ROOT) + " %_!")
                        + "&page=" + page + "&size=1");
                assertEquals(200, response.statusCode());
                assertTrue(response.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
                JsonNode result = admin.json(response);
                assertEquals(2, result.path("totalItems").asLong());
                assertEquals(2, result.path("totalPages").asInt());
                assertEquals(page, result.path("page").asInt());
                assertEquals(1, result.path("size").asInt());
                JsonNode item = result.path("items").get(0);
                assertEquals(Set.of("id", "displayName"),
                        item.propertyStream().map(java.util.Map.Entry::getKey).collect(Collectors.toSet()));
                assertEquals(expected.get(page).toString(), item.path("id").asText());
                assertEquals(marker + " %_! Ana", item.path("displayName").asText());
            }
            var all = admin.json(admin.get(DIRECTORY + "?q=" + encode("  " + marker + "  ")));
            assertEquals(3, all.path("totalItems").asLong());
            assertEquals(third.id().toString(), all.path("items").get(2).path("id").asText());
            var beyond = admin.json(admin.get(DIRECTORY + "?q=" + encode(marker) + "&page=4&size=1"));
            assertTrue(beyond.path("items").isEmpty());
            assertEquals(3, beyond.path("totalItems").asLong());
            assertEquals(0, admin.json(admin.get(DIRECTORY + "?q=no-" + UUID.randomUUID())).path("totalItems").asLong());
        }
    }

    @Test
    void lookedUpTechnicianCanBeAssignedAndEligibilityIsRevalidated() throws Exception {
        String name = "Assignable " + UUID.randomUUID();
        Account selected = named("TECHNICIAN", name);
        Account owner = account("REQUESTER");
        Account actor = account("ADMIN");
        try (var admin = browser(); var requester = browser(); var technician = browser()) {
            login(admin, actor);
            login(requester, owner);
            login(technician, selected);
            var found = admin.json(admin.get(DIRECTORY + "?q=" + encode(name))).path("items").get(0);
            String id = found.path("id").asText();
            assertEquals(selected.id().toString(), id);
            var created = open(requester, request());
            assertEquals(201, created.statusCode());
            String ticket = admin.json(created).path("id").asText();
            String assignment = TICKETS + "/" + ticket + "/assignments";
            String body = mapper.writeValueAsString(java.util.Map.of("assigneeId", id));
            jdbc.update("UPDATE users SET role = 'REQUESTER' WHERE id = ?", selected.id());
            problem(admin.post(assignment, JSON, body, admin.csrf()), 400, "VALIDATION_ERROR");
            assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM ticket_events WHERE ticket_id = ? AND kind='ASSIGNED'",
                    Long.class, UUID.fromString(ticket)));
            jdbc.update("UPDATE users SET role = 'TECHNICIAN' WHERE id = ?", selected.id());
            var response = admin.post(assignment, JSON, body, admin.csrf());
            assertEquals(200, response.statusCode());
            assertEquals(id, admin.json(response).path("assignee").path("id").asText());
            assertEquals(200, technician.get(TICKETS + "/" + ticket).statusCode());
            assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM ticket_events WHERE ticket_id = ? AND kind='ASSIGNED'",
                    Long.class, UUID.fromString(ticket)));
        }
    }

    private Account named(String role, String name) {
        Account result = account(role);
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", name, result.id());
        return result;
    }

    private String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}

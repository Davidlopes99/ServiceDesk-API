package br.com.davidlopes.servicedesk;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles("local")
class OpenApiIT extends TicketHttpTest {
    @Test
    void publishesLocalSwaggerAndMatchesTheExportedContract() throws Exception {
        try (var client = browser()) {
            var ui = client.get("/swagger-ui/index.html");
            assertEquals(200, ui.statusCode());
            assertTrue(ui.body().contains("Swagger UI"));
            assertEquals(200, client.get("/v3/api-docs/swagger-config").statusCode());
            var document = client.get("/v3/api-docs");
            assertEquals(200, document.statusCode());
            var json = client.json(document);
            var paths = json.path("paths");
            assertEquals(Set.of(TICKETS, TICKETS + "/summary", TICKETS + "/{ticketId}", TICKETS + "/{ticketId}/assignments",
                    TICKETS + "/{ticketId}/transitions", TICKETS + "/{ticketId}/comments", TICKETS + "/{ticketId}/history",
                    CATEGORIES, "/api/v1/administration/technicians", "/api/v1/auth/csrf", "/api/v1/auth/login", "/api/v1/auth/logout",
                    "/api/v1/auth/register", "/api/v1/auth/me", "/actuator/health"), paths.propertyStream()
                    .map(java.util.Map.Entry::getKey).collect(Collectors.toSet()));
            var list = paths.path(TICKETS).path("get");
            assertEquals(Set.of("page", "size", "q", "status", "priority", "categoryId"),
                    list.path("parameters").valueStream().map(node -> node.path("name").asText()).collect(Collectors.toSet()));
            assertTrue(paths.path("/api/v1/auth/login").path("post").path("requestBody").path("content")
                    .has("application/x-www-form-urlencoded"));
            assertTrue(paths.path(TICKETS + "/{ticketId}/comments").path("post").path("responses").has("201"));
            assertTrue(paths.path(TICKETS + "/{ticketId}/transitions").path("post").path("responses").path("409")
                    .path("content").has("application/problem+json"));
            assertEquals("X-CSRF-TOKEN", json.at("/components/securitySchemes/csrf/name").asText());
            assertEquals("JSESSIONID", json.at("/components/securitySchemes/session/name").asText());
            assertEquals("/", json.at("/servers/0/url").asText());
            Path exported = Path.of("docs", "openapi.json");
            if (Boolean.getBoolean("servicedesk.openapi.update")) {
                Files.writeString(exported, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(json) + "\n");
            }
            assertEquals(mapper.readTree(Files.readString(exported)), json, "Run the documented OpenAPI export when changing the API.");
        }
    }

    @Test
    void verifiesSensitiveActuatorEndpointsStayUnavailableLocally() throws Exception {
        try (var client = browser()) {
            var response = client.get("/actuator/health");
            assertEquals(200, response.statusCode());
            assertEquals(mapper.readTree("{\"status\":\"UP\"}"), client.json(response));
            for (String endpoint : List.of("env", "configprops", "beans", "heapdump", "metrics")) {
                assertEquals(404, client.get("/actuator/" + endpoint).statusCode(), endpoint);
            }
        }
    }
}

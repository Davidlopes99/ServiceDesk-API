package br.com.davidlopes.servicedesk;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "servicedesk.workspace.max-sessions=2", "servicedesk.workspace.idle-seconds=8",
        "servicedesk.workspace.lifetime-seconds=120", "servicedesk.workspace.starts-per-ip=20",
        "servicedesk.workspace.cleanup-ms=200"})
@ActiveProfiles({"public-demo", "workspace-demo"})
@Import(WorkspaceDemoIT.Database.class)
class WorkspaceDemoIT {
    @TestConfiguration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "servicedesk.test.external-workspace", havingValue = "false", matchIfMissing = true)
    static class Database {
        @Bean @ServiceConnection
        PostgreSQLContainer database() { return new PostgreSQLContainer("postgres:17.12").withDatabaseName("servicedesk_public_demo"); }
    }

    @DynamicPropertySource
    static void external(DynamicPropertyRegistry properties) {
        String url = System.getenv("SERVICEDESK_WORKSPACE_TEST_URL");
        if (url == null) return;
        if (!url.matches("jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/servicedesk_public_demo"))
            throw new IllegalArgumentException("Use a dedicated local workspace test database");
        properties.add("servicedesk.test.external-workspace", () -> "true");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("SERVICEDESK_TEST_DB_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("SERVICEDESK_TEST_DB_PASSWORD"));
    }

    @LocalServerPort int port;
    @Autowired JsonMapper mapper;
    @Autowired JdbcTemplate jdbc;
    private static final String API = "/api/v1";
    private static final String TICKETS = API + "/tickets";
    private static final String COMMENT = "{\"body\":\"I checked the fictional issue.\"}";

    @AfterEach
    void expiredSchemasAreCleaned() throws InterruptedException {
        for (int i = 0; i < 60; i++) {
            if (schemas() == 0) return;
            Thread.sleep(200);
        }
        assertEquals(0, schemas());
    }

    private int schemas() {
        return jdbc.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname ~ '^sd_ws_[0-9a-f]{32}$'", Integer.class);
    }

    private int ownershipLocks() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM pg_locks WHERE locktype='advisory' AND granted
                AND classid=1935962209 AND objid=31
                AND database=(SELECT oid FROM pg_database WHERE datname=current_database())
                """, Integer.class);
    }

    @Test
    void releasesIdleDatabaseLeaseAndReacquiresForNextVisitor() throws Exception {
        try (var first = new Visitor(); var second = new Visitor()) {
            first.start();
            assertEquals(1, ownershipLocks());
            for (int i = 0; i < 60 && (schemas() != 0 || ownershipLocks() != 0); i++) Thread.sleep(200);
            assertEquals(0, schemas());
            assertEquals(0, ownershipLocks());
            assertEquals(401, first.get("/tickets").statusCode());
            second.start();
            assertEquals(1, ownershipLocks());
            assertEquals(4, second.json(second.get("/tickets")).get("totalItems").asInt());
        }
    }

    @Test
    void twoVisitorsHaveIndependentRolesTicketsCommentsHistoryAndDirectory() throws Exception {
        try (var a = new Visitor(); var b = new Visitor(); var blocked = new Visitor()) {
            a.start(); b.start();
            assertEquals(2, schemas());
            assertEquals(429, blocked.post("/demo/start", null).statusCode());
            assertEquals(4, a.json(a.get("/tickets")).get("totalItems").asInt());
            assertEquals(4, b.json(b.get("/tickets")).get("totalItems").asInt());
            var summaryA = a.json(a.get("/tickets/summary"));
            assertEquals(1, summaryA.get("open").asInt());
            assertEquals(1, summaryA.get("inProgress").asInt());
            assertEquals(1, summaryA.get("resolved").asInt());
            assertEquals(1, summaryA.get("closed").asInt());
            assertEquals(4, summaryA.get("total").asInt());
            String body = "{\"title\":\"Practice printer issue\",\"description\":\"The fictional office printer is unavailable.\","
                    + "\"priority\":\"HIGH\",\"categoryId\":\"3f5a152d-60e1-4fb1-8ef9-3f206ab1082b\"}";
            assertEquals(400, a.post("/tickets", body.replace("Practice printer issue", "Private text")).statusCode());
            var first = a.request("/tickets", body);
            var second = a.request("/tickets", body);
            var one = a.http.sendAsync(first, HttpResponse.BodyHandlers.ofString());
            var two = a.http.sendAsync(second, HttpResponse.BodyHandlers.ofString());
            var results = java.util.List.of(one.get(), two.get());
            assertEquals(java.util.Set.of(201, 429), java.util.Set.of(results.get(0).statusCode(), results.get(1).statusCode()));
            String id = a.json(results.stream().filter(response -> response.statusCode() == 201).findFirst().orElseThrow()).get("id").asText();
            assertEquals(5, a.json(a.get("/tickets")).get("totalItems").asInt());
            assertEquals(2, a.json(a.get("/tickets/summary")).get("open").asInt());
            assertEquals(4, b.json(b.get("/tickets")).get("totalItems").asInt());
            assertEquals(1, b.json(b.get("/tickets/summary")).get("open").asInt());
            // Parallel read-only requests on the same workspace execute safely on readLock
            var parallelReads = java.util.List.of(
                    a.http.sendAsync(a.builder("/tickets/summary").GET().build(), HttpResponse.BodyHandlers.ofString()),
                    a.http.sendAsync(a.builder("/tickets/" + id).GET().build(), HttpResponse.BodyHandlers.ofString()),
                    a.http.sendAsync(a.builder("/tickets/" + id + "/comments").GET().build(), HttpResponse.BodyHandlers.ofString()),
                    a.http.sendAsync(a.builder("/tickets/" + id + "/history").GET().build(), HttpResponse.BodyHandlers.ofString()));
            for (var future : parallelReads) assertEquals(200, future.get().statusCode());
            assertEquals(0, b.json(b.get("/tickets?q=Practice%20printer")).get("totalItems").asInt());
            assertEquals(403, a.get("/administration/technicians").statusCode());
            a.role("ADMIN"); b.role("ADMIN");
            String techA = a.json(a.get("/administration/technicians?size=1")).get("items").get(0).get("id").asText();
            String techB = b.json(b.get("/administration/technicians")).get("items").get(0).get("id").asText();
            assertNotEquals(techA, techB);
            for (String suffix : java.util.List.of("", "/history", "/comments")) assertEquals(404, b.get("/tickets/" + id + suffix).statusCode());
            assertEquals(404, b.post("/tickets/" + id + "/assignments", "{\"assigneeId\":\"" + techB + "\"}").statusCode());
            assertEquals(404, a.post("/tickets/" + id + "/assignments", "{\"assigneeId\":\"" + techB + "\"}").statusCode());
            assertEquals(404, b.post("/tickets/" + id + "/comments", COMMENT).statusCode());
            assertEquals(404, b.post("/tickets/" + id + "/transitions", "{\"targetStatus\":\"RESOLVED\"}").statusCode());
            assertEquals(200, a.post("/tickets/" + id + "/assignments", "{\"assigneeId\":\"" + techA + "\"}").statusCode());
            a.role("TECHNICIAN"); b.role("TECHNICIAN");
            assertEquals(403, a.get("/administration/technicians").statusCode());
            assertEquals(404, b.get("/tickets/" + id).statusCode());
            for (int i = 0; i < 10; i++) assertEquals(201, a.post("/tickets/" + id + "/comments", COMMENT).statusCode());
            assertEquals(429, a.post("/tickets/" + id + "/comments", COMMENT).statusCode());
            assertEquals(10, a.json(a.get("/tickets/" + id + "/comments?size=2")).get("totalItems").asInt());
            assertEquals(200, a.post("/tickets/" + id + "/transitions", "{\"targetStatus\":\"RESOLVED\"}").statusCode());
            a.role("REQUESTER"); b.role("REQUESTER");
            assertEquals(200, a.post("/tickets/" + id + "/transitions", "{\"targetStatus\":\"CLOSED\"}").statusCode());
            assertEquals("CLOSED", a.json(a.get("/tickets/" + id)).get("status").asText());
            assertEquals(14, a.json(a.get("/tickets/" + id + "/history?size=2")).get("totalItems").asInt());
            assertEquals(404, b.get("/tickets/" + id).statusCode());
            assertEquals(403, a.post("/auth/register", "{}").statusCode());
            assertEquals(403, a.post("/auth/login", "{}").statusCode());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sd_demo_base.users", Integer.class));
        }
    }

    @Test
    void csrfRotationResetAndRateLimit() throws Exception {
        try (var a = new Visitor()) {
            a.start();
            String oldCookie = a.cookie, oldToken = a.token;
            String previous = a.json(a.get("/tickets")).get("items").get(0).get("id").asText();
            assertEquals(403, a.http.send(HttpRequest.newBuilder(a.uri("/demo/role")).header("Cookie", a.cookie)
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{\"role\":\"ADMIN\"}")).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode());
            a.role("ADMIN");
            assertNotEquals(oldCookie, a.cookie);
            assertNotEquals(oldToken, a.token);
            assertEquals(200, a.post("/demo/reset", null).statusCode());
            a.csrf();
            assertEquals("REQUESTER", a.json(a.get("/auth/me")).get("role").asText());
            assertEquals(404, a.get("/tickets/" + previous).statusCode());
            assertEquals(1, schemas());
            HttpResponse<String> response = null;
            for (int i = 0; i < 65; i++) {
                response = a.get("/tickets");
                if (response.statusCode() == 429) break;
                assertEquals(200, response.statusCode());
            }
            assertNotNull(response);
            assertEquals(429, response.statusCode());
            assertEquals("60", response.headers().firstValue("Retry-After").orElse(""));
        }
    }

    @Test
    void lostDatabaseLeaseInvalidatesOldWorkspaceAndRecoversOnNextStart() throws Exception {
        try (var old = new Visitor(); var fresh = new Visitor()) {
            old.start();
            String oldTicket = old.json(old.get("/tickets")).get("items").get(0).get("id").asText();
            Integer pid = jdbc.queryForObject("""
                    SELECT pid FROM pg_locks WHERE locktype='advisory' AND granted
                    AND classid=1935962209 AND objid=31
                    AND database=(SELECT oid FROM pg_database WHERE datname=current_database())
                    """, Integer.class);
            assertNotNull(pid);
            assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT pg_terminate_backend(?)", Boolean.class, pid));
            var health = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/health")).GET().build();
            assertEquals(503, fresh.http.send(health, HttpResponse.BodyHandlers.ofString()).statusCode());
            assertEquals(401, old.get("/tickets").statusCode());
            fresh.start();
            assertEquals(1, schemas());
            assertEquals(404, fresh.get("/tickets/" + oldTicket).statusCode());
            assertEquals(4, fresh.json(fresh.get("/tickets")).get("totalItems").asInt());
            assertEquals(200, fresh.http.send(health, HttpResponse.BodyHandlers.ofString()).statusCode());
        }
    }

    private final class Visitor implements AutoCloseable {
        final HttpClient http = HttpClient.newHttpClient();
        String cookie, token, header;
        URI uri(String path) { return URI.create("http://127.0.0.1:" + port + API + path); }
        HttpRequest.Builder builder(String path) {
            var builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(20));
            if (cookie != null) builder.header("Cookie", cookie);
            return builder;
        }
        HttpResponse<String> get(String path) throws Exception {
            return handle(http.send(builder(path).GET().build(), HttpResponse.BodyHandlers.ofString()));
        }
        HttpRequest request(String path, String body) {
            var builder = builder(path);
            if (token != null) builder.header(header, token);
            if (body != null) builder.header("Content-Type", "application/json");
            return builder.POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body)).build();
        }
        HttpResponse<String> post(String path, String body) throws Exception {
            if (token == null) csrf();
            return handle(http.send(request(path, body), HttpResponse.BodyHandlers.ofString()));
        }
        HttpResponse<String> handle(HttpResponse<String> response) {
            response.headers().allValues("Set-Cookie").stream().filter(value -> value.startsWith("JSESSIONID="))
                    .forEach(value -> cookie = value.split(";", 2)[0]);
            return response;
        }
        JsonNode json(HttpResponse<String> response) { return mapper.readTree(response.body()); }
        void csrf() throws Exception {
            var result = get("/auth/csrf");
            assertEquals(200, result.statusCode(), result.body());
            var data = json(result);
            token = data.get("token").asText(); header = data.get("headerName").asText();
        }
        void start() throws Exception {
            var result = post("/demo/start", null);
            assertEquals(200, result.statusCode(), result.body());
            assertEquals("REQUESTER", json(result).get("role").asText());
            csrf();
        }
        void role(String role) throws Exception {
            var result = post("/demo/role", mapper.writeValueAsString(Map.of("role", role)));
            assertEquals(200, result.statusCode(), result.body());
            assertEquals(role, json(result).get("role").asText());
            csrf();
        }
        public void close() { http.close(); }
    }
}

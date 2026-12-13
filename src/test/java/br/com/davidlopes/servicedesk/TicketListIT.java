package br.com.davidlopes.servicedesk;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
class TicketListIT extends TicketHttpTest {

    private static final OffsetDateTime BASE_TIME = OffsetDateTime.parse("2026-12-13T16:00:00Z");
    private static final UUID SOFTWARE = UUID.fromString("c70d85fd-628c-43dc-9817-bd4034106050");

    @Test
    void listingDetailAndCountsUseTheSameVisibilityForEveryRole() throws Exception {
        Account owner = account("REQUESTER");
        Account other = account("REQUESTER");
        Account tech = account("TECHNICIAN");
        Account secondTech = account("TECHNICIAN");
        Account admin = account("ADMIN");
        UUID open = insert(owner, null, "OPEN", "HIGH", CATEGORY, "Fila pública de suporte");
        UUID mine = insert(other, tech, "IN_PROGRESS", "LOW", CATEGORY, "Atendimento em curso");
        UUID solved = insert(owner, secondTech, "RESOLVED", "LOW", CATEGORY, "Atendimento resolvido");
        UUID closed = insert(owner, tech, "CLOSED", "MEDIUM", CATEGORY, "Atendimento encerrado");
        Set<UUID> all = Set.of(open, mine, solved, closed);

        try (var client = browser()) {
            problem(client.get(TICKETS), 401, "AUTHENTICATION_REQUIRED");
        }
        assertScope(owner, Set.of(open, solved, closed), all);
        assertScope(other, Set.of(mine), all);
        assertScope(tech, Set.of(open, mine, closed), all);
        assertScope(secondTech, Set.of(open, solved), all);
        assertScope(admin, all, all);
        try (var client = browser()) {
            login(client, owner);
            assertEquals(Set.of(open, solved, closed),
                    Set.copyOf(ids(list(client, "requesterId=" + other.id()))));
        }
    }

    @Test
    void searchesLiteralFragmentsCaseInsensitivelyIncludingAccentsAndPrivateMatches() throws Exception {
        Account owner = account("REQUESTER");
        Account other = account("REQUESTER");
        UUID accented = insert(owner, null, "OPEN", "HIGH", CATEGORY, "Falha de AUTENTICAÇÃO");
        UUID percent = insert(owner, null, "OPEN", "HIGH", CATEGORY, "Uso de CPU 20% no sistema");
        UUID underscore = insert(owner, null, "OPEN", "HIGH", CATEGORY, "Conta r_t não sincroniza");
        UUID escape = insert(owner, null, "OPEN", "HIGH", CATEGORY, "Código x!a no sistema");
        UUID repeatedOne = insert(owner, null, "OPEN", "HIGH", CATEGORY, "Título repetido");
        UUID repeatedTwo = insert(owner, null, "OPEN", "HIGH", CATEGORY, "Título repetido");
        insert(owner, null, "OPEN", "HIGH", CATEGORY, "Uso de CPU 200 no sistema");
        insert(owner, null, "OPEN", "HIGH", CATEGORY, "Conta rat não sincroniza");
        insert(owner, null, "OPEN", "HIGH", CATEGORY, "Código xa no sistema");
        insert(other, null, "OPEN", "HIGH", CATEGORY, "Falha de AUTENTICAÇÃO");

        try (var client = browser()) {
            login(client, owner);
            assertEquals(List.of(accented), ids(list(client, "q=" + encode("ticação"))));
            assertEquals(List.of(percent), ids(list(client, "q=" + encode("20%"))));
            assertEquals(List.of(underscore), ids(list(client, "q=" + encode("r_t"))));
            assertEquals(List.of(escape), ids(list(client, "q=" + encode("x!a"))));
            assertEquals(Set.of(repeatedOne, repeatedTwo), Set.copyOf(ids(list(client, "q=" + encode("RePeTiDo")))));
            assertEquals(0, list(client, "q=" + encode("sem correspondência")).path("totalItems").asInt());
            assertEquals(1, list(client, "q=" + encode("ticação") + "&size=1").path("totalItems").asInt());
        }
    }

    @Test
    void combinesAllFiltersAndVisibilityInItemsAndTotals() throws Exception {
        Account owner = account("REQUESTER");
        Account other = account("REQUESTER");
        Account tech = account("TECHNICIAN");
        UUID expected = insert(owner, null, "OPEN", "HIGH", SOFTWARE, "Falha de login no ambiente");
        insert(other, null, "OPEN", "HIGH", SOFTWARE, "Falha de login no ambiente");
        insert(owner, null, "OPEN", "LOW", SOFTWARE, "Falha de login no ambiente");
        insert(owner, tech, "RESOLVED", "HIGH", SOFTWARE, "Falha de login no ambiente");
        insert(owner, null, "OPEN", "HIGH", CATEGORY, "Falha de login no ambiente");
        insert(owner, null, "OPEN", "HIGH", SOFTWARE, "Troca de equipamento");

        try (var client = browser()) {
            login(client, owner);
            var page = list(client, "status=OPEN&priority=HIGH&categoryId=" + SOFTWARE + "&q=LOGIN&size=1");
            assertEquals(List.of(expected), ids(page));
            assertEquals(1, page.path("totalItems").asInt());
            assertEquals(1, page.path("totalPages").asInt());
            var unknown = list(client, "categoryId=" + UUID.randomUUID());
            assertTrue(ids(unknown).isEmpty());
            assertEquals(0, unknown.path("totalItems").asInt());
            assertEquals(0, unknown.path("totalPages").asInt());
        }
    }

    @Test
    void pagesDeterministicallyWithExactTimestampsTiedAndCountsOnlyAuthorizedRecords() throws Exception {
        Account owner = account("REQUESTER");
        Account other = account("REQUESTER");
        List<UUID> ordered = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            UUID id = new UUID(0, i);
            insert(id, owner, null, "OPEN", "MEDIUM", CATEGORY, "Chamado de ordem " + i, BASE_TIME);
            ordered.addFirst(id);
        }
        UUID newer = UUID.randomUUID();
        insert(newer, owner, null, "OPEN", "MEDIUM", CATEGORY, "Chamado mais recente", BASE_TIME.plusSeconds(1));
        ordered.addFirst(newer);
        insert(other, null, "OPEN", "MEDIUM", CATEGORY, "Chamado de outra conta");

        try (var client = browser()) {
            login(client, owner);
            var defaults = list(client, "");
            assertEquals(0, defaults.path("page").asInt());
            assertEquals(20, defaults.path("size").asInt());
            assertEquals(6, defaults.path("totalItems").asInt());
            assertEquals(ordered, ids(defaults));

            List<UUID> pages = new ArrayList<>();
            for (int page = 0; page < 3; page++) {
                var body = list(client, "size=2&page=" + page);
                assertEquals(3, body.path("totalPages").asInt());
                pages.addAll(ids(body));
            }
            assertEquals(ordered, pages);
            assertEquals(ordered.subList(4, 6), ids(list(client, "size=4&page=1")));
            var empty = list(client, "size=50&page=200");
            assertTrue(ids(empty).isEmpty());
            assertEquals(6, empty.path("totalItems").asInt());
            assertEquals(1, empty.path("totalPages").asInt());
        }
    }

    @Test
    void returnsProblemDetailsForOutOfContractFiltersAndPagination() throws Exception {
        try (var client = browser()) {
            login(client, account("REQUESTER"));
            for (String query : List.of("page=-1", "size=-1", "size=0", "size=51", "size=50&page=201",
                    "page=2147483647&size=50", "page=2147483648", "size=99999999999999999999",
                    "page=1.5", "q=x", "q=" + "a".repeat(101), "status=INVALID",
                    "priority=INVALID", "categoryId=bad-uuid")) {
                problem(client.get(TICKETS + "?" + query), 400, "VALIDATION_ERROR");
            }
        }
    }

    @Test
    void usesBoundSqlAndBatchedSummariesWithAFixedNumberOfQueries() throws Exception {
        Account owner = account("REQUESTER");
        Account tech = account("TECHNICIAN");
        for (int i = 0; i < 22; i++) {
            insert(owner, tech, "IN_PROGRESS", "HIGH", CATEGORY, "Lote 20% número " + i);
        }
        try (var client = browser()) {
            login(client, owner);
            for (int size : List.of(1, 20)) {
                TicketListSqlCapture.clear();
                var page = list(client, "size=" + size + "&priority=HIGH&q=" + encode("20%"));
                assertEquals(22, page.path("totalItems").asInt());
                assertEquals(size, ids(page).size());
                List<String> statements = TicketListSqlCapture.queries();
                assertEquals(4, statements.size(), statements::toString);
                String rows = statements.get(0);
                String count = statements.get(1);
                for (String sql : List.of(rows, count)) {
                    assertTrue(sql.contains("requester_id=?") && sql.contains("priority=?")
                            && sql.contains("ilike ? escape"), sql);
                    assertFalse(sql.contains("20%"), sql);
                }
                assertTrue(rows.contains("order by 8 desc,1 desc"), rows);
                assertTrue(count.contains("count("), count);
                assertFalse(rows.contains("description"), rows);
                assertTrue(statements.get(2).contains("from categories"), statements.get(2));
                assertTrue(statements.get(3).contains("from users"), statements.get(3));
                assertFalse(statements.get(3).contains("password_hash"), statements.get(3));
                assertFalse(statements.get(3).contains("email_normalized"), statements.get(3));
                if (Boolean.getBoolean("servicedesk.e4.printSql") && size == 20) {
                    statements.forEach(sql -> System.out.println("E4 SQL: " + sql));
                }
            }
        }
    }

    private void assertScope(Account account, Set<UUID> visible, Set<UUID> all) throws Exception {
        try (var client = browser()) {
            login(client, account);
            var page = list(client, "");
            assertEquals(visible, Set.copyOf(ids(page)));
            var first = list(client, "size=1");
            assertEquals(visible.size(), first.path("totalItems").asInt());
            assertEquals(visible.size(), first.path("totalPages").asInt());
            for (var item : page.path("items")) {
                assertEquals(9, item.size());
                assertFalse(item.has("description"));
                assertFalse(item.has("version"));
                assertFalse(item.toString().contains("@"));
                assertFalse(item.toString().contains("password"));
                assertEquals(2, item.path("requester").size());
                assertEquals(3, item.path("category").size());
                if (!item.path("assignee").isNull()) {
                    assertEquals(2, item.path("assignee").size());
                }
            }
            for (UUID id : all) {
                assertEquals(visible.contains(id) ? 200 : 404, client.get(TICKETS + "/" + id).statusCode());
            }
        }
    }

    private JsonNode list(AuthHttpClient client, String query) throws Exception {
        var response = client.get(query.isEmpty() ? TICKETS : TICKETS + "?" + query);
        assertEquals(200, response.statusCode(), response::body);
        return client.json(response);
    }

    private List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        for (JsonNode item : page.path("items")) {
            ids.add(UUID.fromString(item.path("id").asText()));
        }
        return ids;
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private UUID insert(Account owner, Account assignee, String status, String priority, UUID category, String title) {
        UUID id = UUID.randomUUID();
        insert(id, owner, assignee, status, priority, category, title, BASE_TIME);
        return id;
    }

    private void insert(UUID id, Account owner, Account assignee, String status, String priority, UUID category,
            String title, OffsetDateTime time) {
        jdbc.update("""
                INSERT INTO tickets (id, requester_id, assignee_id, category_id, title, description, priority, status,
                    version, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                """, id, owner.id(), assignee == null ? null : assignee.id(), category, title,
                DESCRIPTION, priority, status, time, time);
    }
}

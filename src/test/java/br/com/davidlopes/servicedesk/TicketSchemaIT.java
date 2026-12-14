package br.com.davidlopes.servicedesk;

import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
class TicketSchemaIT extends PostgresIntegrationTest {

    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;

    @Test
    void upgradesAnExistingV1SchemaWithoutReseedingCategoriesOrChangingAccounts() {
        String schema = "e3_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        Flyway upgrade = Flyway.configure().dataSource(dataSource).schemas(schema).target("2").cleanDisabled(false).load();
        try {
            Flyway v1 = Flyway.configure().dataSource(dataSource).schemas(schema).target("1").load();
            assertEquals(1, v1.migrate().migrationsExecuted);
            UUID requester = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO %s.users (id, email_normalized, display_name, password_hash, role)
                    VALUES (?, 'upgrade-fixture@example.invalid', 'Fixture', 'placeholder', 'REQUESTER')
                    """.formatted(schema), requester);
            var categories = jdbc.queryForList("SELECT id, slug, name FROM " + schema + ".categories ORDER BY slug");
            assertEquals(3, categories.size());
            assertFalse(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, schema + ".tickets"));

            assertEquals(1, upgrade.migrate().migrationsExecuted);
            assertEquals(List.of("1", "2"), jdbc.queryForList("SELECT version FROM " + schema
                    + ".flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank", String.class));
            assertEquals(categories,
                    jdbc.queryForList("SELECT id, slug, name FROM " + schema + ".categories ORDER BY slug"));
            assertEquals("REQUESTER", jdbc.queryForObject("SELECT role FROM " + schema + ".users WHERE id = ?",
                    String.class, requester));
            assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM " + schema + ".tickets", Long.class));
            assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM " + schema + ".ticket_events", Long.class));
            assertFalse(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, schema + ".comments"));
            assertEquals(0, upgrade.migrate().migrationsExecuted);
        } finally {
            upgrade.clean();
        }
    }
}

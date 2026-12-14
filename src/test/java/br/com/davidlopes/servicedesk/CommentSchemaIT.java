package br.com.davidlopes.servicedesk;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
class CommentSchemaIT extends PostgresIntegrationTest {
    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;

    @Test
    void upgradesV2WithExistingHistoryAndEnforcesTheCommentConstraints() {
        String schema = "e7_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        Flyway v2 = Flyway.configure().dataSource(dataSource).schemas(schema).target("2").load();
        Flyway upgrade = Flyway.configure().dataSource(dataSource).schemas(schema).cleanDisabled(false).load();
        try {
            assertEquals(2, v2.migrate().migrationsExecuted);
            UUID author = UUID.randomUUID();
            UUID technician = UUID.randomUUID();
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO %s.users (id,email_normalized,display_name,password_hash,role)
                    VALUES (?, 'requester@example.invalid','Fixture','placeholder','REQUESTER'),
                           (?, 'technician@example.invalid','Fixture','placeholder','TECHNICIAN')
                    """.formatted(schema), author, technician);
            jdbc.update("""
                    INSERT INTO %s.tickets (id,requester_id,assignee_id,category_id,title,description,priority,status,
                        version,created_at,updated_at)
                    SELECT ?,?,?,id,'Fixture E7','Fixture da migration V3.','HIGH','RESOLVED',2,now(),now()
                    FROM %s.categories WHERE slug='acesso'
                    """.formatted(schema, schema), first, author, technician);
            jdbc.update("""
                    INSERT INTO %s.tickets (id,requester_id,category_id,title,description,priority,status,
                        version,created_at,updated_at)
                    SELECT ?,?,id,'Fixture E7','Segundo chamado fictício.','HIGH','OPEN',0,now(),now()
                    FROM %s.categories WHERE slug='software'
                    """.formatted(schema, schema), second, author);
            jdbc.update("""
                    INSERT INTO %s.ticket_events (ticket_id,actor_id,kind,from_status,to_status,assignee_id,created_at)
                    VALUES (?,?,'CREATED',NULL,'OPEN',NULL,now()),
                           (?,?,'ASSIGNED','OPEN','IN_PROGRESS',?,now()),
                           (?,?,'STATUS_CHANGED','IN_PROGRESS','RESOLVED',NULL,now())
                    """.formatted(schema), first, author, first, technician, technician, first, technician);
            String oldFields = "id,ticket_id,actor_id,kind,from_status,to_status,assignee_id,created_at";
            var history = jdbc.queryForList("SELECT " + oldFields + " FROM " + schema + ".ticket_events ORDER BY id");
            var users = jdbc.queryForList("SELECT * FROM " + schema + ".users ORDER BY id");
            var tickets = jdbc.queryForList("SELECT * FROM " + schema + ".tickets ORDER BY id");
            assertEquals(1, upgrade.migrate().migrationsExecuted);
            assertEquals(0, upgrade.migrate().migrationsExecuted);
            assertEquals(List.of("1", "2", "3"), jdbc.queryForList("SELECT version FROM " + schema
                    + ".flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank", String.class));
            assertEquals(history, jdbc.queryForList("SELECT " + oldFields + " FROM " + schema + ".ticket_events ORDER BY id"));
            assertEquals(tickets, jdbc.queryForList("SELECT * FROM " + schema + ".tickets ORDER BY id"));
            assertEquals(users, jdbc.queryForList("SELECT * FROM " + schema + ".users ORDER BY id"));
            assertEquals(0L, jdbc.queryForObject("SELECT count(comment_id) FROM " + schema + ".ticket_events", Long.class));

            UUID comment = UUID.randomUUID();
            String insertComment = "INSERT INTO " + schema
                    + ".comments (id,ticket_id,author_id,body,created_at) VALUES (?,?,?,?,now())";
            String insertEvent = "INSERT INTO " + schema + ".ticket_events"
                    + " (ticket_id,actor_id,kind,comment_id,from_status,to_status,assignee_id,created_at)"
                    + " VALUES (?,?,?,?,?,?,?,now())";
            jdbc.update(insertComment, comment, first, author, "Comentário");
            fails("23503", insertComment, UUID.randomUUID(), UUID.randomUUID(), author, "Comentário");
            fails("23503", insertComment, UUID.randomUUID(), first, UUID.randomUUID(), "Comentário");
            fails("23514", insertComment, UUID.randomUUID(), first, author, " \t\n");
            fails("23502", insertComment, UUID.randomUUID(), first, author, null);
            fails("22001", insertComment, UUID.randomUUID(), first, author, "x".repeat(2001));
            fails("23503", insertEvent, first, author, "COMMENT_ADDED", UUID.randomUUID(), null, null, null);
            fails("23503", insertEvent, second, author, "COMMENT_ADDED", comment, null, null, null);
            fails("23514", insertEvent, first, author, "COMMENT_ADDED", null, null, null, null);
            fails("23514", insertEvent, first, author, "COMMENT_ADDED", comment, "OPEN", null, null);
            fails("23514", insertEvent, first, author, "COMMENT_ADDED", comment, null, null, technician);
            fails("23514", insertEvent, first, author, "CREATED", comment, null, "OPEN", null);
            fails("23514", insertEvent, first, author, "ASSIGNED", comment, "OPEN", "IN_PROGRESS", technician);
            fails("23514", insertEvent, first, author, "STATUS_CHANGED", comment, "RESOLVED", "CLOSED", null);
            fails("23514", insertEvent, first, author, "CREATED", null, null, null, null);
            fails("23514", insertEvent, first, author, "ASSIGNED", null, null, "IN_PROGRESS", technician);
            fails("23514", insertEvent, first, author, "STATUS_CHANGED", null, "IN_PROGRESS", null, null);
            jdbc.update(insertEvent, first, author, "COMMENT_ADDED", comment, null, null, null);
            fails("23505", insertEvent, first, author, "COMMENT_ADDED", comment, null, null, null);
            assertEquals(1L, jdbc.queryForObject("SELECT count(comment_id) FROM " + schema + ".ticket_events", Long.class));
        } finally {
            upgrade.clean();
        }
    }

    private void fails(String state, String sql, Object... params) {
        var exception = assertThrows(DataAccessException.class, () -> jdbc.update(sql, params));
        var cause = assertInstanceOf(SQLException.class, exception.getMostSpecificCause());
        assertEquals(state, cause.getSQLState());
        if (Boolean.getBoolean("servicedesk.e7.printSql")) {
            System.out.println("E7 integrity rejected SQLSTATE " + state);
        }
    }
}

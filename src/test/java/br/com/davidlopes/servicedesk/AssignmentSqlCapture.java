package br.com.davidlopes.servicedesk;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class AssignmentSqlCapture implements StatementInspector {

    record Observation(String status, long version, String transactionId, String isolation) { }
    record Race(UUID ticket, CyclicBarrier barrier, ConcurrentLinkedQueue<Observation> observations) { }

    private final ObjectProvider<JdbcTemplate> jdbc;
    private final ConcurrentLinkedQueue<String> statements = new ConcurrentLinkedQueue<>();
    private volatile Race race;

    AssignmentSqlCapture(ObjectProvider<JdbcTemplate> jdbc) {
        this.jdbc = jdbc;
    }

    Race start(UUID ticket) {
        statements.clear();
        Race attempt = new Race(ticket, new CyclicBarrier(2), new ConcurrentLinkedQueue<>());
        race = attempt;
        return attempt;
    }

    void stop() {
        race = null;
    }

    List<String> statements() {
        return List.copyOf(statements);
    }

    @Override
    public String inspect(String sql) {
        Race attempt = race;
        if (attempt == null) {
            return sql;
        }
        statements.add(sql);
        if (sql.startsWith("update tickets set ")) {
            if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new IllegalStateException("A atribuição precisa de uma transação ativa.");
            }
            // Read through the same Spring-bound JDBC connection just before Hibernate prepares its UPDATE.
            Observation observed = jdbc.getObject().queryForObject("""
                    SELECT status, version, pg_current_xact_id()::text, current_setting('transaction_isolation')
                    FROM tickets WHERE id = ?
                    """, (row, index) -> new Observation(row.getString(1), row.getLong(2),
                    row.getString(3), row.getString(4)), attempt.ticket());
            attempt.observations().add(observed);
            try {
                attempt.barrier().await(8, TimeUnit.SECONDS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Corrida interrompida antes do UPDATE.", error);
            } catch (BrokenBarrierException | TimeoutException error) {
                throw new IllegalStateException("As duas transações não chegaram à barreira.", error);
            }
        }
        return sql;
    }
}

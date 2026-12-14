package br.com.davidlopes.servicedesk;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class CommentSqlCapture implements StatementInspector {
    record Observation(String status, long version, String transactionId, boolean afterBeforeCompletion) { }

    static final class Gate {
        private final CompletableFuture<Observation> arrival = new CompletableFuture<>();
        private final CompletableFuture<Void> release = new CompletableFuture<>();

        Observation await() {
            return get(arrival);
        }

        void release() {
            release.complete(null);
        }

        void stop(Observation observation) {
            arrival.complete(observation);
            get(release);
        }

        private static <T> T get(CompletableFuture<T> future) {
            try {
                return future.get(12, TimeUnit.SECONDS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Verificação interrompida.", error);
            } catch (ExecutionException | TimeoutException error) {
                throw new IllegalStateException("A etapa esperada da transação não foi alcançada.", error);
            }
        }
    }

    record Race(UUID ticket, Gate comment, Gate close) { }
    record Reader(UUID ticket, String queryTable, Gate gate) { }

    private final ObjectProvider<JdbcTemplate> jdbc;
    private final ConcurrentLinkedQueue<String> statements = new ConcurrentLinkedQueue<>();
    private final ThreadLocal<Boolean> beforeCompletion = new ThreadLocal<>();
    private volatile Race race;
    private volatile Reader reader;

    CommentSqlCapture(ObjectProvider<JdbcTemplate> jdbc) {
        this.jdbc = jdbc;
    }

    Race startRace(UUID ticket) {
        clear();
        Race attempt = new Race(ticket, new Gate(), new Gate());
        race = attempt;
        return attempt;
    }

    Reader startReader(UUID ticket, String queryTable) {
        Reader attempt = new Reader(ticket, queryTable, new Gate());
        reader = attempt;
        return attempt;
    }

    void stop() {
        race = null;
        reader = null;
    }

    void clear() {
        statements.clear();
    }

    List<String> statements() {
        return List.copyOf(statements);
    }

    @Override
    public String inspect(String sql) {
        statements.add(sql);
        Race attempt = race;
        if (attempt != null) {
            if (sql.startsWith("insert into comments")) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void beforeCompletion() {
                        beforeCompletion.set(true);
                    }

                    @Override
                    public void afterCompletion(int status) {
                        beforeCompletion.remove();
                    }
                });
            }
            if (sql.startsWith("update tickets set status=")) {
                attempt.close().stop(observe(attempt.ticket()));
            } else if (sql.startsWith("update tickets set version=")) {
                attempt.comment().stop(observe(attempt.ticket()));
            }
        }
        Reader reading = reader;
        if (reading != null && sql.startsWith("select ") && sql.contains(" from " + reading.queryTable() + " ")
                && !sql.contains("count(")) {
            reading.gate().stop(observe(reading.ticket()));
        }
        return sql;
    }

    private Observation observe(UUID ticket) {
        return jdbc.getObject().queryForObject("""
                SELECT status,version,pg_current_xact_id()::text FROM tickets WHERE id=?
                """, (row, index) -> new Observation(row.getString(1), row.getLong(2), row.getString(3),
                Boolean.TRUE.equals(beforeCompletion.get())), ticket);
    }
}

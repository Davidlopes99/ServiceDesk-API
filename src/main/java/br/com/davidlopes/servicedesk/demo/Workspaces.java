package br.com.davidlopes.servicedesk.demo;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import javax.sql.DataSource;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpSession;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Service
@Profile("workspace-demo")
@DependsOnDatabaseInitialization
class Workspaces {
    static final String SESSION_KEY = Workspaces.class.getName();
    private final DataSource dataSource;
    private final int capacity, idle, lifetime, requests, startsPerIp;
    private final Map<String, Workspace> spaces = new HashMap<>();
    private final ArrayDeque<Instant> starts = new ArrayDeque<>();
    private final Map<String, ArrayDeque<Instant>> addresses = new HashMap<>();
    private volatile Connection ownership;
    private volatile boolean ownershipLost;
    private volatile Instant lastLeaseCheck = Instant.EPOCH;

    Workspaces(DataSource dataSource,
            @Value("${servicedesk.workspace.max-sessions}") int capacity,
            @Value("${servicedesk.workspace.idle-seconds}") int idle,
            @Value("${servicedesk.workspace.lifetime-seconds}") int lifetime,
            @Value("${servicedesk.workspace.requests-per-minute}") int requests,
            @Value("${servicedesk.workspace.starts-per-ip}") int startsPerIp) {
        this.dataSource = dataSource;
        if (capacity < 1 || capacity > 20 || idle < 1 || lifetime < idle || lifetime > 3600
                || requests < 1 || requests > 60 || startsPerIp < 1 || startsPerIp > 20) {
            throw new IllegalArgumentException("Invalid workspace limits");
        }
        this.capacity = capacity;
        this.idle = idle;
        this.lifetime = lifetime;
        this.requests = requests;
        this.startsPerIp = startsPerIp;
    }

    @PostConstruct
    void bootstrap() throws SQLException {
        initialize();
        releaseIdleOwnership();
    }

    void initialize() throws SQLException {
        Connection candidate = dataSource.getConnection();
        try {
            try (var query = candidate.createStatement();
                    var result = query.executeQuery("SELECT current_database(), pg_try_advisory_lock(1935962209, 31)")) {
                if (!result.next() || !result.getString(1).equals("servicedesk_public_demo") || !result.getBoolean(2)) {
                    throw new IllegalStateException("Dedicated demo database or exclusive instance unavailable");
                }
            }
            List<String> old = new ArrayList<>();
            try (var query = candidate.createStatement();
                    var result = query.executeQuery("SELECT nspname FROM pg_namespace WHERE nspname ~ '^sd_ws_[0-9a-f]{32}$'")) {
                while (result.next()) old.add(result.getString(1));
            }
            for (String schema : old) drop(schema);
            spaces.clear();
            ownership = candidate;
            lastLeaseCheck = Instant.now();
            ownershipLost = false;
        } catch (SQLException | RuntimeException failure) {
            discard(candidate);
            throw failure;
        }
    }

    @PreDestroy
    synchronized void close() throws SQLException {
        if (ownership != null) {
            if (ownershipLost) {
                discard(ownership);
                return;
            }
            try (var query = ownership.createStatement()) {
                query.execute("SELECT pg_advisory_unlock(1935962209, 31)");
            } finally {
                ownership.close();
            }
        }
    }

    private synchronized void releaseIdleOwnership() {
        if (!spaces.isEmpty() || ownershipLost || ownership == null) return;
        Connection connection = ownership;
        try {
            try (var query = connection.createStatement()) {
                query.execute("SELECT pg_advisory_unlock(1935962209, 31)");
            }
            connection.close();
        } catch (SQLException unavailable) {
            discard(connection);
        } finally {
            ownership = null;
            lastLeaseCheck = Instant.EPOCH;
        }
    }

    synchronized Workspace get(HttpSession session) {
        if (session == null || ownershipLost) return null;
        Object key;
        try { key = session.getAttribute(SESSION_KEY); }
        catch (IllegalStateException expired) { return null; }
        return key instanceof String id ? spaces.get(id) : null;
    }

    synchronized Workspace start(HttpSession session, String address, Workspace previous) {
        if (get(session) != previous) throw new ApiProblems.Failure(ApiProblems.Kind.ACCESS_DENIED);
        Instant now = Instant.now();
        starts.removeIf(time -> !time.isAfter(now.minusSeconds(600)));
        addresses.values().forEach(times -> times.removeIf(time -> !time.isAfter(now.minusSeconds(600))));
        addresses.entrySet().removeIf(entry -> entry.getValue().isEmpty());
        var times = addresses.get(address);
        if ((previous == null && spaces.size() >= capacity) || starts.size() >= 20
                || (times != null && times.size() >= startsPerIp)) {
            throw new ApiProblems.Failure(ApiProblems.Kind.DEMO_LIMIT);
        }
        if (!ownerReady() && !recoverOwnership()) {
            throw new ApiProblems.Failure(ApiProblems.Kind.DEMO_UNAVAILABLE);
        }
        if (get(session) != previous) {
            releaseIdleOwnership();
            throw new ApiProblems.Failure(ApiProblems.Kind.ACCESS_DENIED);
        }
        starts.add(now);
        addresses.computeIfAbsent(address, key -> new ArrayDeque<>()).add(now);
        String schema = "sd_ws_" + UUID.randomUUID().toString().replace("-", "");
        Workspace next = new Workspace(schema, now);
        try {
            Flyway.configure().dataSource(dataSource).defaultSchema(schema).schemas(schema)
                    .locations("classpath:db/migration").cleanDisabled(true).load().migrate();
            seed(next);
            if (previous != null) {
                drop(previous.schema);
                spaces.remove(previous.schema);
            }
            session.setAttribute(SESSION_KEY, schema);
            spaces.put(schema, next);
            return next;
        } catch (Exception failure) {
            try { drop(schema); } catch (Exception cleanup) { failure.addSuppressed(cleanup); }
            releaseIdleOwnership();
            throw new IllegalStateException("Could not prepare demo workspace", failure);
        }
    }

    boolean expired(Workspace workspace, Instant now) {
        synchronized (workspace) {
            return !now.isBefore(workspace.created.plusSeconds(lifetime))
                    || !now.isBefore(workspace.last.plusSeconds(idle));
        }
    }

    boolean admit(Workspace workspace, Instant now) {
        synchronized (workspace) {
            if (expired(workspace, now)) return false;
            workspace.calls.removeIf(time -> !time.isAfter(now.minusSeconds(60)));
            if (workspace.calls.size() >= requests) throw new ApiProblems.Failure(ApiProblems.Kind.DEMO_LIMIT);
            workspace.calls.add(now);
            workspace.last = now;
            return true;
        }
    }

    @Scheduled(fixedDelayString = "${servicedesk.workspace.cleanup-ms}")
    void cleanup() {
        if (ownershipLost) return;
        List<Workspace> snapshot;
        synchronized (this) { snapshot = List.copyOf(spaces.values()); }
        for (Workspace space : snapshot) {
            if (!space.lock.writeLock().tryLock()) continue;
            try {
                synchronized (this) {
                    if (spaces.get(space.schema) == space && expired(space, Instant.now())) {
                        if (!ownerReady()) return;
                        drop(space.schema);
                        spaces.remove(space.schema);
                    }
                }
            } finally {
                space.lock.writeLock().unlock();
            }
        }
        releaseIdleOwnership();
    }

    synchronized boolean healthy() {
        return (spaces.isEmpty() && ownership == null && !ownershipLost) || ownerReady();
    }

    synchronized boolean ownerReady() {
        Connection connection = ownership;
        if (ownershipLost || connection == null) return false;
        synchronized (connection) {
            try {
                if (connection.isValid(2)) {
                    lastLeaseCheck = Instant.now();
                    return true;
                }
            } catch (SQLException unavailable) {
                // A lost lease requires a process restart before schema maintenance can resume.
            }
            ownershipLost = true;
            return false;
        }
    }

    boolean requestLeaseReady() {
        return !ownershipLost && (Instant.now().isBefore(lastLeaseCheck.plusSeconds(30)) || ownerReady());
    }

    private synchronized boolean recoverOwnership() {
        if (ownerReady()) return true;
        List<Workspace> locked = new ArrayList<>();
        try {
            for (Workspace workspace : spaces.values()) {
                if (!workspace.lock.writeLock().tryLock()) return false;
                locked.add(workspace);
            }
            if (ownership != null) discard(ownership);
            ownership = null;
            initialize();
            return true;
        } catch (SQLException | RuntimeException unavailable) {
            return false;
        } finally {
            for (Workspace workspace : locked) workspace.lock.writeLock().unlock();
        }
    }

    private void discard(Connection connection) {
        try { connection.abort(Runnable::run); }
        catch (SQLException alreadyClosed) { /* Closed or unavailable. */ }
        finally {
            try { connection.close(); } catch (SQLException alreadyClosed) { /* No reuse. */ }
        }
    }

    private void drop(String schema) {
        if (!schema.matches("sd_ws_[0-9a-f]{32}")) throw new IllegalArgumentException("Invalid workspace schema");
        try (var connection = dataSource.getConnection(); var query = connection.createStatement()) {
            query.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        } catch (SQLException error) {
            throw new IllegalStateException("Could not clean expired workspace", error);
        }
    }

    private void seed(Workspace workspace) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            connection.setSchema(workspace.schema);
            connection.setAutoCommit(false);
            try (var users = connection.prepareStatement("""
                    INSERT INTO users(id,email_normalized,display_name,password_hash,role)
                    VALUES (?,?,?,'!interactive-login-disabled',?)
                    """);
                    var ticket = connection.prepareStatement("""
                    INSERT INTO tickets(id,requester_id,assignee_id,category_id,title,description,priority,status,
                    version,created_at,updated_at)
                    VALUES (?,?,?,'3f5a152d-60e1-4fb1-8ef9-3f206ab1082b',?,
                    'Fictional help desk training scenario.', 'MEDIUM', ?, ?, now(), now())
                    """);
                    var event = connection.prepareStatement("""
                    INSERT INTO ticket_events(ticket_id,actor_id,kind,from_status,to_status,assignee_id,created_at)
                    VALUES (?,?,?,?,?,?,now())
                    """)) {
                var requester = UUID.randomUUID();
                var technician = UUID.randomUUID();
                var admin = UUID.randomUUID();
                insertUser(users, requester, "requester", "Demo Requester", "REQUESTER");
                insertUser(users, technician, "technician", "Demo Technician", "TECHNICIAN");
                insertUser(users, admin, "admin", "Demo Administrator", "ADMIN");
                String[] statuses = {"OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"};
                String[] titles = {"Portal access", "Workstation login", "Practice permissions", "Test account restored"};
                for (int index = 0; index < statuses.length; index++) {
                    UUID id = UUID.randomUUID();
                    ticket.setObject(1, id);
                    ticket.setObject(2, requester);
                    ticket.setObject(3, index == 0 ? null : technician);
                    ticket.setString(4, titles[index]);
                    ticket.setString(5, statuses[index]);
                    ticket.setInt(6, index);
                    ticket.executeUpdate();
                    insertEvent(event, id, requester, "CREATED", null, "OPEN", null);
                    if (index >= 1) insertEvent(event, id, admin, "ASSIGNED", "OPEN", "IN_PROGRESS", technician);
                    if (index >= 2) insertEvent(event, id, technician, "STATUS_CHANGED", "IN_PROGRESS", "RESOLVED", null);
                    if (index >= 3) insertEvent(event, id, requester, "STATUS_CHANGED", "RESOLVED", "CLOSED", null);
                }
                connection.commit();
            } catch (SQLException failure) {
                connection.rollback();
                throw failure;
            } finally {
                connection.setAutoCommit(true);
                connection.setSchema(WorkspaceScope.BASE);
            }
        }
    }

    private void insertUser(java.sql.PreparedStatement statement, UUID id, String email, String name, String role)
            throws SQLException {
        statement.setObject(1, id);
        statement.setString(2, email + "@workspace.invalid");
        statement.setString(3, name);
        statement.setString(4, role);
        statement.executeUpdate();
    }

    private void insertEvent(java.sql.PreparedStatement statement, UUID id, UUID actor, String kind,
            String from, String to, UUID assignee) throws SQLException {
        statement.setObject(1, id);
        statement.setObject(2, actor);
        statement.setString(3, kind);
        statement.setString(4, from);
        statement.setString(5, to);
        statement.setObject(6, assignee);
        statement.executeUpdate();
    }

    static final class Workspace {
        final String schema;
        final Instant created;
        Instant last;
        final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        final ArrayDeque<Instant> calls = new ArrayDeque<>();

        Workspace(String schema, Instant now) {
            this.schema = schema;
            this.created = now;
            this.last = now;
        }
    }
}

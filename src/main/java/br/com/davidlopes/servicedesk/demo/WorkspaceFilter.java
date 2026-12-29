package br.com.davidlopes.servicedesk.demo;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Component
@Profile("workspace-demo")
@Order(-101)
class WorkspaceFilter extends OncePerRequestFilter {
    private final Workspaces spaces;
    private final ApiProblems problems;

    WorkspaceFilter(Workspaces spaces, ApiProblems problems) {
        this.spaces = spaces;
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        if (path.equals("/api/v1/auth/login")) {
            problems.write(request, response, ApiProblems.Kind.ACCESS_DENIED);
            return;
        }
        if (path.equals("/api/v1/auth/register")) {
            problems.write(request, response, ApiProblems.Kind.REGISTRATION_DISABLED);
            return;
        }
        var session = request.getSession(false);
        var workspace = spaces.get(session);
        if (workspace == null) {
            if (path.equals("/api/v1/auth/csrf") || path.equals("/api/v1/demo/start")) {
                chain.doFilter(request, response);
            } else {
                invalidate(session);
                problems.write(request, response, ApiProblems.Kind.AUTHENTICATION_REQUIRED);
            }
            return;
        }

        boolean readOnly = ("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()))
                && !path.equals("/api/v1/auth/csrf");
        Lock requestLock = readOnly ? workspace.lock.readLock() : workspace.lock.writeLock();
        try {
            if (!requestLock.tryLock(5, TimeUnit.SECONDS)) {
                limited(response, request);
                return;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            limited(response, request);
            return;
        }
        try {
            if (spaces.get(session) != workspace || spaces.expired(workspace, Instant.now()) || !spaces.requestLeaseReady()) {
                invalidate(session);
                problems.write(request, response, ApiProblems.Kind.AUTHENTICATION_REQUIRED);
                return;
            }
            try {
                if (!spaces.admit(workspace, Instant.now())) {
                    invalidate(session);
                    problems.write(request, response, ApiProblems.Kind.AUTHENTICATION_REQUIRED);
                    return;
                }
            } catch (ApiProblems.Failure failure) {
                limited(response, request);
                return;
            }
            try (var ignored = WorkspaceScope.enter(workspace.schema)) {
                chain.doFilter(request, response);
            } catch (IOException | ServletException failure) {
                throw failure;
            } catch (Exception failure) {
                throw new ServletException(failure);
            }
        } finally {
            requestLock.unlock();
        }
    }

    private void invalidate(jakarta.servlet.http.HttpSession session) {
        if (session == null) return;
        try { session.invalidate(); } catch (IllegalStateException alreadyExpired) { /* Already invalidated. */ }
    }

    private void limited(HttpServletResponse response, HttpServletRequest request) throws IOException {
        response.setHeader("Retry-After", "60");
        problems.write(request, response, ApiProblems.Kind.DEMO_LIMIT);
    }
}

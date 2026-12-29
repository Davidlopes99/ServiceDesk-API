package br.com.davidlopes.servicedesk.demo;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WorkspaceFilterConcurrencyTest {

    @Test
    void parallelGetRequestsOverlapWhilePostRemainsExclusive() throws Exception {
        Workspaces spaces = mock(Workspaces.class);
        ApiProblems problems = mock(ApiProblems.class);
        WorkspaceFilter filter = new WorkspaceFilter(spaces, problems);
        Workspaces.Workspace workspace = new Workspaces.Workspace("sd_ws_0123456789abcdef0123456789abcdef", Instant.now());
        MockHttpSession session = new MockHttpSession();

        when(spaces.get(any(HttpSession.class))).thenReturn(workspace);
        when(spaces.expired(eq(workspace), any(Instant.class))).thenReturn(false);
        when(spaces.requestLeaseReady()).thenReturn(true);
        when(spaces.admit(eq(workspace), any(Instant.class))).thenReturn(true);

        CountDownLatch twoReadsInside = new CountDownLatch(2);
        CountDownLatch releaseReads = new CountDownLatch(1);
        CountDownLatch writeEntered = new CountDownLatch(1);
        AtomicBoolean writeRanDuringRead = new AtomicBoolean(false);

        var pool = Executors.newFixedThreadPool(3);
        try {
            Future<Void> getOne = pool.submit(() -> {
                var req = new MockHttpServletRequest("GET", "/api/v1/tickets/summary");
                req.setServletPath("/api/v1/tickets/summary");
                req.setSession(session);
                filter.doFilterInternal(req, new MockHttpServletResponse(), (r, s) -> {
                    assertEquals(workspace.schema, WorkspaceScope.schema());
                    twoReadsInside.countDown();
                    try {
                        assertTrue(twoReadsInside.await(2, TimeUnit.SECONDS), "Concurrent GETs must overlap on readLock");
                        assertTrue(releaseReads.await(2, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        fail(e);
                    }
                });
                return null;
            });

            Future<Void> getTwo = pool.submit(() -> {
                var req = new MockHttpServletRequest("GET", "/api/v1/categories");
                req.setServletPath("/api/v1/categories");
                req.setSession(session);
                filter.doFilterInternal(req, new MockHttpServletResponse(), (r, s) -> {
                    assertEquals(workspace.schema, WorkspaceScope.schema());
                    twoReadsInside.countDown();
                    try {
                        assertTrue(twoReadsInside.await(2, TimeUnit.SECONDS), "Concurrent GETs must overlap on readLock");
                        assertTrue(releaseReads.await(2, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        fail(e);
                    }
                });
                return null;
            });

            assertTrue(twoReadsInside.await(2, TimeUnit.SECONDS),
                    "Two parallel GET requests must enter the filter concurrently");

            // While reads are active, a write lock (used by cleanup/reset/POST) cannot acquire immediately.
            assertFalse(workspace.lock.writeLock().tryLock(),
                    "writeLock must be blocked while GET requests hold readLock");

            Future<Void> postWrite = pool.submit(() -> {
                var req = new MockHttpServletRequest("POST", "/api/v1/tickets");
                req.setServletPath("/api/v1/tickets");
                req.setSession(session);
                FilterChain chain = (r, s) -> {
                    if (releaseReads.getCount() > 0) {
                        writeRanDuringRead.set(true);
                    }
                    writeEntered.countDown();
                };
                filter.doFilterInternal(req, new MockHttpServletResponse(), chain);
                return null;
            });

            // Confirm POST is still blocked while reads have not finished
            assertFalse(writeEntered.await(150, TimeUnit.MILLISECONDS),
                    "POST request must wait for active GET requests before acquiring writeLock");

            releaseReads.countDown();
            getOne.get(3, TimeUnit.SECONDS);
            getTwo.get(3, TimeUnit.SECONDS);
            postWrite.get(3, TimeUnit.SECONDS);

            assertTrue(writeEntered.await(2, TimeUnit.SECONDS));
            assertFalse(writeRanDuringRead.get(), "POST must never run concurrently with active GETs");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void csrfGetUsesExclusiveWriteLockToAvoidSessionTokenRace() throws Exception {
        Workspaces spaces = mock(Workspaces.class);
        ApiProblems problems = mock(ApiProblems.class);
        WorkspaceFilter filter = new WorkspaceFilter(spaces, problems);
        Workspaces.Workspace workspace = new Workspaces.Workspace("sd_ws_0123456789abcdef0123456789abcdef", Instant.now());
        MockHttpSession session = new MockHttpSession();

        when(spaces.get(any(HttpSession.class))).thenReturn(workspace);
        when(spaces.expired(eq(workspace), any(Instant.class))).thenReturn(false);
        when(spaces.requestLeaseReady()).thenReturn(true);
        when(spaces.admit(eq(workspace), any(Instant.class))).thenReturn(true);

        CountDownLatch csrfEntered = new CountDownLatch(1);
        workspace.lock.readLock().lock();
        var pool = Executors.newSingleThreadExecutor();
        try {
            Future<Void> csrfCall = pool.submit(() -> {
                var req = new MockHttpServletRequest("GET", "/api/v1/auth/csrf");
                req.setServletPath("/api/v1/auth/csrf");
                req.setSession(session);
                filter.doFilterInternal(req, new MockHttpServletResponse(), (r, s) -> csrfEntered.countDown());
                return null;
            });
            assertFalse(csrfEntered.await(150, TimeUnit.MILLISECONDS),
                    "GET /api/v1/auth/csrf must wait on writeLock while a readLock is held");
            workspace.lock.readLock().unlock();
            csrfCall.get(3, TimeUnit.SECONDS);
            assertTrue(csrfEntered.await(2, TimeUnit.SECONDS));
        } finally {
            if (workspace.lock.getReadHoldCount() > 0) workspace.lock.readLock().unlock();
            pool.shutdownNow();
        }
    }

    @Test
    void rejectsRequestWhenAdmitDetectsExpiration() throws Exception {
        Workspaces spaces = mock(Workspaces.class);
        ApiProblems problems = mock(ApiProblems.class);
        WorkspaceFilter filter = new WorkspaceFilter(spaces, problems);
        Workspaces.Workspace workspace = new Workspaces.Workspace("sd_ws_0123456789abcdef0123456789abcdef", Instant.now());
        MockHttpSession session = new MockHttpSession();

        when(spaces.get(any(HttpSession.class))).thenReturn(workspace);
        when(spaces.expired(eq(workspace), any(Instant.class))).thenReturn(false);
        when(spaces.requestLeaseReady()).thenReturn(true);
        when(spaces.admit(eq(workspace), any(Instant.class))).thenReturn(false);

        AtomicBoolean chainCalled = new AtomicBoolean(false);
        var req = new MockHttpServletRequest("GET", "/api/v1/tickets/summary");
        req.setServletPath("/api/v1/tickets/summary");
        req.setSession(session);
        var res = new MockHttpServletResponse();

        filter.doFilterInternal(req, res, (r, s) -> chainCalled.set(true));

        assertFalse(chainCalled.get(), "Expired workspace detected during admit() must not enter filter chain");
        assertTrue(session.isInvalid());
        verify(problems).write(req, res, ApiProblems.Kind.AUTHENTICATION_REQUIRED);
    }
}

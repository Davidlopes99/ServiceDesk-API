package br.com.davidlopes.servicedesk.demo;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;
import static org.junit.jupiter.api.Assertions.*;

class WorkspaceLimitsTest {
    @Test
    void idleAndAbsoluteExpiryAreIndependent() {
        var policy = new Workspaces(null, 20, 1800, 3600, 60, 3);
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        var space = new Workspaces.Workspace("sd_ws_0123456789abcdef0123456789abcdef", created);
        assertFalse(policy.expired(space, created.plusSeconds(1799)));
        assertTrue(policy.expired(space, created.plusSeconds(1800)));
        space.last = created.plusSeconds(3599);
        assertFalse(policy.expired(space, created.plusSeconds(3599)));
        assertTrue(policy.expired(space, created.plusSeconds(3600)));
    }

    @Test
    void rollingLimitRecoversWithoutExtendingAnExpiredWorkspace() {
        var policy = new Workspaces(null, 20, 1800, 3600, 60, 3);
        Instant created = Instant.parse("2026-01-01T00:00:00Z");
        var space = new Workspaces.Workspace("sd_ws_0123456789abcdef0123456789abcdef", created);
        for (int i = 0; i < 60; i++) assertTrue(policy.admit(space, created));
        assertThrows(ApiProblems.Failure.class, () -> policy.admit(space, created.plusSeconds(59)));
        assertTrue(policy.admit(space, created.plusSeconds(60)));
        assertFalse(policy.admit(space, created.plusSeconds(1860)));
    }
}

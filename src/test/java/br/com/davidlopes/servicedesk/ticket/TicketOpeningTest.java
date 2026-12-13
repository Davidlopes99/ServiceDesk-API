package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TicketOpeningTest {

    private final UUID requester = UUID.randomUUID();
    private final UUID category = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-13T12:00:00Z");

    @Test
    void opensForTheRequesterWithoutAnAssigneeAndUsesTheServerTime() {
        Ticket ticket = Ticket.open(requester, category, "Acesso ao ambiente",
                "A conta de teste ficou sem acesso.", TicketPriority.HIGH, now);

        assertNotNull(ticket.id());
        assertEquals(requester, ticket.requesterId());
        assertEquals(category, ticket.categoryId());
        assertEquals(TicketStatus.OPEN, ticket.status());
        assertNull(ticket.assigneeId());
        assertEquals(TicketPriority.HIGH, ticket.priority());
        assertEquals("Acesso ao ambiente", ticket.title());
        assertEquals("A conta de teste ficou sem acesso.", ticket.description());
        assertEquals(now, ticket.createdAt());
        assertEquals(now, ticket.updatedAt());
    }

    @Test
    void rejectsMissingRequesterCategoryOrPriority() {
        assertThrows(IllegalArgumentException.class, () -> open(null, category, TicketPriority.LOW));
        assertThrows(IllegalArgumentException.class, () -> open(requester, null, TicketPriority.LOW));
        assertThrows(IllegalArgumentException.class, () -> open(requester, category, null));
    }

    private Ticket open(UUID requesterId, UUID categoryId, TicketPriority priority) {
        return Ticket.open(requesterId, categoryId, "Acesso ao ambiente",
                "A conta de teste ficou sem acesso.", priority, now);
    }
}

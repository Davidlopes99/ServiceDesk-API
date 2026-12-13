package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class TicketAssignmentTest {

    private static final Instant OPENED = Instant.parse("2026-12-13T12:00:00Z");
    private static final Instant ASSIGNED = OPENED.plusSeconds(60);
    private final UUID requester = UUID.randomUUID();
    private final UUID category = UUID.randomUUID();
    private final UUID technician = UUID.randomUUID();
    private final Ticket ticket = Ticket.open(requester, category, "Falha no acesso", "O acesso está indisponível.",
            TicketPriority.HIGH, OPENED);

    @Test
    void assignsAnOpenTicketAndOnlyChangesAssignmentStateAndTimestamp() {
        UUID id = ticket.id();
        ticket.assign(technician, ASSIGNED);
        assertEquals(technician, ticket.assigneeId());
        assertEquals(TicketStatus.IN_PROGRESS, ticket.status());
        assertEquals(ASSIGNED, ticket.updatedAt());
        assertEquals(OPENED, ticket.createdAt());
        assertEquals(id, ticket.id());
        assertEquals(requester, ticket.requesterId());
        assertEquals(category, ticket.categoryId());
        assertEquals(TicketPriority.HIGH, ticket.priority());
        assertEquals("Falha no acesso", ticket.title());
        assertEquals("O acesso está indisponível.", ticket.description());
        assertNull(ReflectionTestUtils.getField(ticket, "version"));
    }

    @Test
    void rejectsAnIncompatibleState() {
        ReflectionTestUtils.setField(ticket, "status", TicketStatus.CLOSED);
        assertThrows(Ticket.StateConflict.class, () -> ticket.assign(technician, ASSIGNED));
        assertNull(ticket.assigneeId());
        assertEquals(OPENED, ticket.updatedAt());
    }

    @Test
    void rejectsAnExistingAssigneeEvenIfTheStateWouldOtherwiseAllowAssignment() {
        ReflectionTestUtils.setField(ticket, "assigneeId", technician);
        assertThrows(Ticket.StateConflict.class, () -> ticket.assign(UUID.randomUUID(), ASSIGNED));
        assertEquals(technician, ticket.assigneeId());
        assertEquals(OPENED, ticket.updatedAt());
    }

    @Test
    void rejectsMissingTechnicianOrTime() {
        assertThrows(IllegalArgumentException.class, () -> ticket.assign(null, ASSIGNED));
        assertThrows(IllegalArgumentException.class, () -> ticket.assign(technician, null));
        assertEquals(TicketStatus.OPEN, ticket.status());
        assertNull(ticket.assigneeId());
    }

    @Test
    void maintainsTimestampOrderIfTheClockMovesBackwards() {
        ticket.assign(technician, OPENED.minusSeconds(1));
        assertEquals(OPENED, ticket.updatedAt());
    }
}

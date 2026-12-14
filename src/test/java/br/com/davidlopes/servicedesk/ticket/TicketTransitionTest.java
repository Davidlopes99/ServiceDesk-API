package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class TicketTransitionTest {
    private static final Instant OPENED = Instant.parse("2026-12-13T12:00:00Z");
    private static final Instant ASSIGNED = OPENED.plusSeconds(60);
    private static final Instant RESOLVED = OPENED.plusSeconds(120);
    private static final Instant CLOSED = OPENED.plusSeconds(180);

    private final UUID requester = UUID.randomUUID();
    private final UUID category = UUID.randomUUID();
    private final UUID technician = UUID.randomUUID();
    private final Ticket ticket = Ticket.open(requester, category, "Falha no acesso", "O acesso está indisponível.",
            TicketPriority.HIGH, OPENED);

    @Test
    void resolvesAnAssignedTicketAndPreservesItsAttributes() {
        UUID id = ticket.id();
        ticket.assign(technician, ASSIGNED);
        ticket.resolve(RESOLVED);
        assertState(TicketStatus.RESOLVED, RESOLVED, technician);
        assertEquals(id, ticket.id());
    }

    @Test
    void closesAResolvedTicketAndPreservesItsAttributes() {
        ticket.assign(technician, ASSIGNED);
        ticket.resolve(RESOLVED);
        ticket.close(CLOSED);
        assertState(TicketStatus.CLOSED, CLOSED, technician);
    }

    @Test
    void rejectsResolutionOfOpenAndClosingOfInProgressWithoutChanges() {
        assertThrows(Ticket.StateConflict.class, () -> ticket.resolve(RESOLVED));
        assertState(TicketStatus.OPEN, OPENED, null);
        ticket.assign(technician, ASSIGNED);
        assertThrows(Ticket.StateConflict.class, () -> ticket.close(CLOSED));
        assertState(TicketStatus.IN_PROGRESS, ASSIGNED, technician);
    }

    @Test
    void rejectsRepeatedTransitionsAndAnyChangeAfterClosing() {
        ticket.assign(technician, ASSIGNED);
        ticket.resolve(RESOLVED);
        assertThrows(Ticket.StateConflict.class, () -> ticket.resolve(CLOSED));
        assertState(TicketStatus.RESOLVED, RESOLVED, technician);
        ticket.close(CLOSED);
        assertThrows(Ticket.StateConflict.class, () -> ticket.close(CLOSED.plusSeconds(10)));
        assertThrows(Ticket.StateConflict.class, () -> ticket.resolve(CLOSED.plusSeconds(10)));
        assertState(TicketStatus.CLOSED, CLOSED, technician);
    }

    @Test
    void rejectsMissingTimesAndKeepsTimestampsMonotonic() {
        ticket.assign(technician, ASSIGNED);
        assertThrows(IllegalArgumentException.class, () -> ticket.resolve(null));
        assertState(TicketStatus.IN_PROGRESS, ASSIGNED, technician);
        ticket.resolve(OPENED);
        assertState(TicketStatus.RESOLVED, ASSIGNED, technician);
        assertThrows(IllegalArgumentException.class, () -> ticket.close(null));
        assertState(TicketStatus.RESOLVED, ASSIGNED, technician);
    }

    private void assertState(TicketStatus status, Instant updatedAt, UUID assignee) {
        assertEquals(status, ticket.status());
        assertEquals(updatedAt, ticket.updatedAt());
        assertEquals(assignee, ticket.assigneeId());
        assertEquals(requester, ticket.requesterId());
        assertEquals(category, ticket.categoryId());
        assertEquals(TicketPriority.HIGH, ticket.priority());
        assertEquals("Falha no acesso", ticket.title());
        assertEquals("O acesso está indisponível.", ticket.description());
        assertEquals(OPENED, ticket.createdAt());
        assertNull(ReflectionTestUtils.getField(ticket, "version"));
    }
}

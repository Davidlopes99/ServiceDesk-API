package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

import static org.junit.jupiter.api.Assertions.*;

class CommentTest {
    @Test
    void trimsTheEdgesAndKeepsTheInteriorAsPlainText() {
        UUID ticket = UUID.randomUUID();
        UUID author = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-13T12:00:00Z");
        var request = new CreateCommentRequest(" \n<b>Exemplo</b>\ntexto\t ");
        var comment = Comment.create(ticket, author, request, now);
        assertNotNull(comment.id());
        assertEquals(ticket, comment.ticketId());
        assertEquals(author, comment.authorId());
        assertEquals("<b>Exemplo</b>\ntexto", comment.body());
        assertEquals(now, comment.createdAt());

        var event = TicketEvent.commentAdded(comment);
        assertEquals(comment.id(), event.commentId());
        assertEquals(author, event.actorId());
        assertEquals(now, event.createdAt());
        assertEquals(TicketEventKind.COMMENT_ADDED, event.kind());
        assertNull(event.fromStatus());
        assertNull(event.toStatus());
        assertNull(event.assigneeId());
    }

    @Test
    void validatesAfterNormalizationAndCountsUnicodeCodePoints() {
        assertEquals("x", new CreateCommentRequest(" x ").body());
        assertEquals("😀".repeat(2000), new CreateCommentRequest(" " + "😀".repeat(2000) + "\n").body());
        assertThrows(ApiProblems.Failure.class, () -> new CreateCommentRequest(null));
        assertThrows(ApiProblems.Failure.class, () -> new CreateCommentRequest(" \t\n"));
        assertThrows(ApiProblems.Failure.class, () -> new CreateCommentRequest("\u00a0\u202f"));
        assertThrows(ApiProblems.Failure.class, () -> new CreateCommentRequest("a\0b"));
        assertThrows(ApiProblems.Failure.class, () -> new CreateCommentRequest("😀".repeat(2001)));
    }

    @Test
    void checksTheAggregateStateWithoutChangingTheTicket() {
        var ticket = Ticket.open(UUID.randomUUID(), UUID.randomUUID(), "Problema de acesso", "Falha ao acessar o sistema.",
                TicketPriority.HIGH, Instant.EPOCH);
        assertDoesNotThrow(ticket::requireOpenForComments);
        ticket.assign(UUID.randomUUID(), Instant.EPOCH.plusSeconds(1));
        assertDoesNotThrow(ticket::requireOpenForComments);
        ticket.resolve(Instant.EPOCH.plusSeconds(2));
        assertDoesNotThrow(ticket::requireOpenForComments);
        ticket.close(Instant.EPOCH.plusSeconds(3));
        assertThrows(Ticket.StateConflict.class, ticket::requireOpenForComments);
        assertEquals(TicketStatus.CLOSED, ticket.status());
        assertEquals(Instant.EPOCH.plusSeconds(3), ticket.updatedAt());
    }
}

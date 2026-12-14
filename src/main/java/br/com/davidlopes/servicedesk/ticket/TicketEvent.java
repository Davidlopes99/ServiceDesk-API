package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "ticket_events")
class TicketEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ticket_id", nullable = false)
    private UUID ticketId;

    @Column(name = "actor_id", nullable = false)
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TicketEventKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 16)
    private TicketStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", length = 16)
    private TicketStatus toStatus;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    @Column(name = "comment_id")
    private UUID commentId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TicketEvent() {
    }

    static TicketEvent created(Ticket ticket) {
        TicketEvent event = new TicketEvent();
        event.ticketId = ticket.id();
        event.actorId = ticket.requesterId();
        event.kind = TicketEventKind.CREATED;
        event.toStatus = ticket.status();
        event.createdAt = ticket.createdAt();
        return event;
    }

    static TicketEvent assigned(Ticket ticket, UUID actorId) {
        TicketEvent event = new TicketEvent();
        event.ticketId = ticket.id();
        event.actorId = actorId;
        event.kind = TicketEventKind.ASSIGNED;
        event.fromStatus = TicketStatus.OPEN;
        event.toStatus = ticket.status();
        event.assigneeId = ticket.assigneeId();
        event.createdAt = ticket.updatedAt();
        return event;
    }

    static TicketEvent statusChanged(Ticket ticket, UUID actorId, TicketStatus previousStatus) {
        TicketEvent event = new TicketEvent();
        event.ticketId = ticket.id();
        event.actorId = actorId;
        event.kind = TicketEventKind.STATUS_CHANGED;
        event.fromStatus = previousStatus;
        event.toStatus = ticket.status();
        event.createdAt = ticket.updatedAt();
        return event;
    }

    static TicketEvent commentAdded(Comment comment) {
        TicketEvent event = new TicketEvent();
        event.ticketId = comment.ticketId();
        event.actorId = comment.authorId();
        event.kind = TicketEventKind.COMMENT_ADDED;
        event.commentId = comment.id();
        event.createdAt = comment.createdAt();
        return event;
    }

    long id() { return id; }
    UUID actorId() { return actorId; }
    TicketEventKind kind() { return kind; }
    TicketStatus fromStatus() { return fromStatus; }
    TicketStatus toStatus() { return toStatus; }
    UUID assigneeId() { return assigneeId; }
    UUID commentId() { return commentId; }
    Instant createdAt() { return createdAt; }
}

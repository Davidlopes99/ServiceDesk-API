package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.DynamicUpdate;

@Entity
@Table(name = "tickets")
@DynamicUpdate
class Ticket {

    @Id
    private UUID id;

    @Column(name = "requester_id", nullable = false, updatable = false)
    private UUID requesterId;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, length = 4000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private TicketPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TicketStatus status;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Ticket() {
    }

    static Ticket open(UUID requesterId, UUID categoryId, String title, String description,
            TicketPriority priority, Instant now) {
        if (requesterId == null || categoryId == null || priority == null || now == null) {
            throw new IllegalArgumentException("Solicitante, categoria, prioridade e instante de abertura são obrigatórios.");
        }

        Ticket ticket = new Ticket();
        ticket.id = UUID.randomUUID();
        ticket.requesterId = requesterId;
        ticket.categoryId = categoryId;
        ticket.title = title;
        ticket.description = description;
        ticket.priority = priority;
        ticket.status = TicketStatus.OPEN;
        ticket.createdAt = now;
        ticket.updatedAt = now;
        return ticket;
    }

    void assign(UUID technicianId, Instant now) {
        if (technicianId == null || now == null) {
            throw new IllegalArgumentException("Técnico e instante de atribuição são obrigatórios.");
        }
        if (status != TicketStatus.OPEN || assigneeId != null) {
            throw new StateConflict();
        }
        assigneeId = technicianId;
        status = TicketStatus.IN_PROGRESS;
        updatedAt = now.isBefore(updatedAt) ? updatedAt : now;
    }

    void resolve(Instant now) {
        changeStatus(TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, now);
    }

    void close(Instant now) {
        changeStatus(TicketStatus.RESOLVED, TicketStatus.CLOSED, now);
    }

    void requireOpenForComments() {
        if (status == TicketStatus.CLOSED) {
            throw new StateConflict();
        }
    }

    private void changeStatus(TicketStatus expected, TicketStatus target, Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("O instante da transição é obrigatório.");
        }
        if (status != expected) {
            throw new StateConflict();
        }
        status = target;
        updatedAt = now.isBefore(updatedAt) ? updatedAt : now;
    }

    static final class StateConflict extends RuntimeException {
    }

    UUID id() { return id; }
    UUID requesterId() { return requesterId; }
    UUID assigneeId() { return assigneeId; }
    UUID categoryId() { return categoryId; }
    String title() { return title; }
    String description() { return description; }
    TicketPriority priority() { return priority; }
    TicketStatus status() { return status; }
    Instant createdAt() { return createdAt; }
    Instant updatedAt() { return updatedAt; }
}

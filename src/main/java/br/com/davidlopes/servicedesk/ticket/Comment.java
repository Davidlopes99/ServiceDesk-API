package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "comments")
class Comment {
    @Id
    private UUID id;
    @Column(name = "ticket_id", nullable = false)
    private UUID ticketId;
    @Column(name = "author_id", nullable = false)
    private UUID authorId;
    @Column(nullable = false, length = 2000)
    private String body;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Comment() {
    }

    static Comment create(UUID ticketId, UUID authorId, CreateCommentRequest request, Instant now) {
        Comment comment = new Comment();
        comment.id = UUID.randomUUID();
        comment.ticketId = ticketId;
        comment.authorId = authorId;
        comment.body = request.body();
        comment.createdAt = now;
        return comment;
    }

    UUID id() { return id; }
    UUID ticketId() { return ticketId; }
    UUID authorId() { return authorId; }
    String body() { return body; }
    Instant createdAt() { return createdAt; }
}

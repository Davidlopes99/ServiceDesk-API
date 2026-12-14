package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import br.com.davidlopes.servicedesk.identity.AccountSummary;

record CommentResponse(UUID id, AccountSummary author, String body, Instant createdAt) {

    static CommentResponse from(Comment comment, AccountSummary author) {
        return new CommentResponse(comment.id(), author, comment.body(), comment.createdAt());
    }

    record Page(List<CommentResponse> items, int page, int size, long totalItems, int totalPages) {
    }
}

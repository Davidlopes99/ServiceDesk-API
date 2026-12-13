package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import br.com.davidlopes.servicedesk.category.CategoryResponse;
import br.com.davidlopes.servicedesk.identity.AccountSummary;

record TicketResponse(UUID id, String title, String description, TicketPriority priority, TicketStatus status,
        CategoryResponse category, AccountSummary requester, AccountSummary assignee, Instant createdAt,
        Instant updatedAt) {
}

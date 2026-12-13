package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import br.com.davidlopes.servicedesk.category.CategoryResponse;
import br.com.davidlopes.servicedesk.identity.AccountSummary;

record TicketPageResponse(List<Item> items, int page, int size, long totalItems, int totalPages) {

    record Item(UUID id, String title, TicketPriority priority, TicketStatus status, CategoryResponse category,
            AccountSummary requester, AccountSummary assignee, Instant createdAt, Instant updatedAt) {
    }
}

package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.List;

import br.com.davidlopes.servicedesk.identity.AccountSummary;

record TicketHistoryResponse(List<Item> items, int page, int size, long totalItems, int totalPages) {

    record Item(long id, TicketEventKind kind, Instant createdAt, AccountSummary actor,
            TicketStatus fromStatus, TicketStatus toStatus, AccountSummary assignee) {
    }
}

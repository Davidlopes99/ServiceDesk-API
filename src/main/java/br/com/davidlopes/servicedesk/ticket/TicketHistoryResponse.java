package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import br.com.davidlopes.servicedesk.identity.AccountSummary;

record TicketHistoryResponse(List<Item> items, int page, int size, long totalItems, int totalPages) {

    record Item(long id, TicketEventKind kind, Instant createdAt, AccountSummary actor,
            TicketStatus fromStatus, TicketStatus toStatus, AccountSummary assignee,
            @JsonInclude(JsonInclude.Include.NON_NULL) UUID commentId) {
    }
}

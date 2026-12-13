package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

interface TicketListRow {
    UUID getId();
    String getTitle();
    TicketPriority getPriority();
    TicketStatus getStatus();
    UUID getCategoryId();
    UUID getRequesterId();
    UUID getAssigneeId();
    Instant getCreatedAt();
    Instant getUpdatedAt();
}

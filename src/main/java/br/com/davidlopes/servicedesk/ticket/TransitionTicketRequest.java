package br.com.davidlopes.servicedesk.ticket;

import jakarta.validation.constraints.NotNull;

record TransitionTicketRequest(@NotNull TargetStatus targetStatus) {
    enum TargetStatus {
        RESOLVED,
        CLOSED
    }
}

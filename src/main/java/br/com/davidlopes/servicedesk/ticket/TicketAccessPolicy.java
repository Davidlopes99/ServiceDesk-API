package br.com.davidlopes.servicedesk.ticket;

import org.springframework.data.jpa.domain.Specification;

import br.com.davidlopes.servicedesk.identity.AccountPrincipal;
import br.com.davidlopes.servicedesk.identity.Role;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

final class TicketAccessPolicy {

    private TicketAccessPolicy() {
    }

    static void requireRequester(AccountPrincipal account) {
        if (account.role() != Role.REQUESTER) {
            throw new ApiProblems.Failure(ApiProblems.Kind.ACCESS_DENIED);
        }
    }

    static Specification<Ticket> visibleTo(AccountPrincipal account) {
        return switch (account.role()) {
            case REQUESTER -> (ticket, query, criteria) -> criteria.equal(ticket.get("requesterId"), account.id());
            case TECHNICIAN -> (ticket, query, criteria) -> criteria.or(
                    criteria.equal(ticket.get("assigneeId"), account.id()),
                    criteria.and(criteria.isNull(ticket.get("assigneeId")),
                            criteria.equal(ticket.get("status"), TicketStatus.OPEN)));
            case ADMIN -> Specification.unrestricted();
        };
    }
}

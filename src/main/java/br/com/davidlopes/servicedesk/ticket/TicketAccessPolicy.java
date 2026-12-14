package br.com.davidlopes.servicedesk.ticket;

import java.util.UUID;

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

    static UUID assignmentTarget(AccountPrincipal actor, UUID requestedId) {
        return switch (actor.role()) {
            case REQUESTER -> throw new ApiProblems.Failure(ApiProblems.Kind.ACCESS_DENIED);
            case TECHNICIAN -> {
                if (requestedId != null) {
                    throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
                }
                yield actor.id();
            }
            case ADMIN -> requestedId;
        };
    }

    static void requireTransition(AccountPrincipal actor, Ticket ticket, TransitionTicketRequest.TargetStatus target) {
        if (actor.role() == Role.ADMIN) {
            return;
        }
        boolean allowed = switch (target) {
            case RESOLVED -> actor.role() == Role.TECHNICIAN && actor.id().equals(ticket.assigneeId());
            case CLOSED -> actor.role() == Role.REQUESTER && actor.id().equals(ticket.requesterId());
        };
        if (!allowed) {
            throw new ApiProblems.Failure(ApiProblems.Kind.ACCESS_DENIED);
        }
    }

    static void requireCommenter(AccountPrincipal actor, Ticket ticket) {
        boolean allowed = switch (actor.role()) {
            case REQUESTER -> actor.id().equals(ticket.requesterId());
            case TECHNICIAN -> actor.id().equals(ticket.assigneeId());
            case ADMIN -> true;
        };
        if (!allowed) {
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

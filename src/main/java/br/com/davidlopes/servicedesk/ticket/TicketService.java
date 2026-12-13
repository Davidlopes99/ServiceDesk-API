package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.davidlopes.servicedesk.category.CategoryResponse;
import br.com.davidlopes.servicedesk.category.CategoryService;
import br.com.davidlopes.servicedesk.identity.AccountDirectory;
import br.com.davidlopes.servicedesk.identity.AccountPrincipal;
import br.com.davidlopes.servicedesk.identity.AccountSummary;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Service
class TicketService {

    private final TicketRepository tickets;
    private final TicketEventRepository events;
    private final CategoryService categories;
    private final AccountDirectory accounts;

    TicketService(TicketRepository tickets, TicketEventRepository events, CategoryService categories,
            AccountDirectory accounts) {
        this.tickets = tickets;
        this.events = events;
        this.categories = categories;
        this.accounts = accounts;
    }

    @Transactional
    public TicketResponse open(AccountPrincipal account, OpenTicketRequest request) {
        TicketAccessPolicy.requireRequester(account);
        CategoryResponse category = categories.require(request.categoryId());
        Ticket ticket = Ticket.open(account.id(), category.id(), request.title(), request.description(),
                request.priority(), Instant.now());
        // Both writes stay in this transaction. The event's foreign key uses the ticket's ID.
        tickets.saveAndFlush(ticket);
        events.save(TicketEvent.created(ticket));
        return detail(ticket, category);
    }

    @Transactional(readOnly = true)
    public TicketResponse get(AccountPrincipal account, UUID id) {
        Specification<Ticket> byId = (ticket, query, criteria) -> criteria.equal(ticket.get("id"), id);
        Ticket ticket = tickets.findOne(byId.and(TicketAccessPolicy.visibleTo(account)))
                .orElseThrow(() -> new ApiProblems.Failure(ApiProblems.Kind.NOT_FOUND));
        return detail(ticket, categories.require(ticket.categoryId()));
    }

    private TicketResponse detail(Ticket ticket, CategoryResponse category) {
        AccountSummary requester = accounts.requireSummary(ticket.requesterId());
        AccountSummary assignee = ticket.assigneeId() == null ? null : accounts.requireSummary(ticket.assigneeId());
        return new TicketResponse(ticket.id(), ticket.title(), ticket.description(), ticket.priority(), ticket.status(),
                category, requester, assignee, ticket.createdAt(), ticket.updatedAt());
    }
}

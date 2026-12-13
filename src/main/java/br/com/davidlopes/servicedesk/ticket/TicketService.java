package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import br.com.davidlopes.servicedesk.category.CategoryResponse;
import br.com.davidlopes.servicedesk.category.CategoryService;
import br.com.davidlopes.servicedesk.identity.AccountDirectory;
import br.com.davidlopes.servicedesk.identity.AccountPrincipal;
import br.com.davidlopes.servicedesk.identity.AccountSummary;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Service
class TicketService {

    private static final Sort LIST_ORDER = Sort.by(Sort.Direction.DESC, "createdAt", "id");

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
        Ticket ticket = visibleTicket(account, id);
        return detail(ticket, categories.require(ticket.categoryId()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketResponse assign(AccountPrincipal actor, UUID id, AssignTicketRequest request) {
        Ticket ticket = visibleTicket(actor, id);
        UUID technicianId = TicketAccessPolicy.assignmentTarget(actor, request.assigneeId());
        AccountSummary assignee = accounts.requireTechnician(technicianId);
        try {
            ticket.assign(technicianId, Instant.now());
        } catch (Ticket.StateConflict conflict) {
            throw new ApiProblems.Failure(ApiProblems.Kind.TICKET_STATE_CONFLICT);
        }
        // Flush the versioned update before the event insert. Both still belong to this transaction.
        tickets.flush();
        events.save(TicketEvent.assigned(ticket, actor.id()));
        return detail(ticket, categories.require(ticket.categoryId()), assignee);
    }

    private Ticket visibleTicket(AccountPrincipal account, UUID id) {
        Specification<Ticket> byId = (ticket, query, criteria) -> criteria.equal(ticket.get("id"), id);
        return tickets.findOne(byId.and(TicketAccessPolicy.visibleTo(account)))
                .orElseThrow(() -> new ApiProblems.Failure(ApiProblems.Kind.NOT_FOUND));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TicketPageResponse list(AccountPrincipal account, TicketListQuery filters) {
        Specification<Ticket> scoped = TicketAccessPolicy.visibleTo(account).and(TicketFilters.matching(filters));
        PageRequest request = PageRequest.of(filters.page(), filters.size(), LIST_ORDER);
        Page<TicketListRow> page = tickets.findBy(scoped, query -> query.as(TicketListRow.class).page(request));
        List<TicketPageResponse.Item> items = page.isEmpty() ? List.of() : listItems(page.getContent());
        return new TicketPageResponse(items, page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages());
    }

    private List<TicketPageResponse.Item> listItems(List<TicketListRow> rows) {
        Set<UUID> categoryIds = new HashSet<>();
        Set<UUID> accountIds = new HashSet<>();
        for (TicketListRow row : rows) {
            categoryIds.add(row.getCategoryId());
            accountIds.add(row.getRequesterId());
            if (row.getAssigneeId() != null) {
                accountIds.add(row.getAssigneeId());
            }
        }
        Map<UUID, CategoryResponse> categorySummaries = categories.summaries(categoryIds);
        Map<UUID, AccountSummary> accountSummaries = accounts.summaries(accountIds);
        return rows.stream().map(row -> new TicketPageResponse.Item(row.getId(), row.getTitle(), row.getPriority(),
                row.getStatus(), categorySummaries.get(row.getCategoryId()), accountSummaries.get(row.getRequesterId()),
                accountSummaries.get(row.getAssigneeId()), row.getCreatedAt(), row.getUpdatedAt())).toList();
    }

    private TicketResponse detail(Ticket ticket, CategoryResponse category) {
        AccountSummary assignee = ticket.assigneeId() == null ? null : accounts.requireSummary(ticket.assigneeId());
        return detail(ticket, category, assignee);
    }

    private TicketResponse detail(Ticket ticket, CategoryResponse category, AccountSummary assignee) {
        AccountSummary requester = accounts.requireSummary(ticket.requesterId());
        return new TicketResponse(ticket.id(), ticket.title(), ticket.description(), ticket.priority(), ticket.status(),
                category, requester, assignee, ticket.createdAt(), ticket.updatedAt());
    }
}

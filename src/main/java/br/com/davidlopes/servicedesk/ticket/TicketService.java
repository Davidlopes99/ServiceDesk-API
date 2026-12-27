package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import br.com.davidlopes.servicedesk.demo.DemoContent;
import br.com.davidlopes.servicedesk.demo.WorkspaceScope;
import br.com.davidlopes.servicedesk.category.CategoryResponse;
import br.com.davidlopes.servicedesk.category.CategoryService;
import br.com.davidlopes.servicedesk.identity.AccountDirectory;
import br.com.davidlopes.servicedesk.identity.AccountPrincipal;
import br.com.davidlopes.servicedesk.identity.AccountSummary;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Service
class TicketService {

    private static final Sort LIST_ORDER = Sort.by(Sort.Direction.DESC, "createdAt", "id");
    private static final Sort HISTORY_ORDER = Sort.by("id");
    private static final Sort COMMENT_ORDER = Sort.by("createdAt", "id");

    private final TicketRepository tickets;
    private final TicketEventRepository events;
    private final CommentRepository comments;
    private final EntityManager entityManager;
    private final CategoryService categories;
    private final AccountDirectory accounts;

    TicketService(TicketRepository tickets, TicketEventRepository events, CategoryService categories,
            AccountDirectory accounts, CommentRepository comments, EntityManager entityManager) {
        this.tickets = tickets;
        this.events = events;
        this.categories = categories;
        this.accounts = accounts;
        this.comments = comments;
        this.entityManager = entityManager;
    }

    @Transactional
    public TicketResponse open(AccountPrincipal account, OpenTicketRequest request) {
        TicketAccessPolicy.requireRequester(account);
        DemoContent.ticket(request.title(), request.description());
        if (WorkspaceScope.active() && tickets.count() >= 5)
            throw new ApiProblems.Failure(ApiProblems.Kind.DEMO_LIMIT);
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
        return tickets.findOne(visibleTicketSpec(account, id))
                .orElseThrow(() -> new ApiProblems.Failure(ApiProblems.Kind.NOT_FOUND));
    }

    private Specification<Ticket> visibleTicketSpec(AccountPrincipal account, UUID id) {
        Specification<Ticket> byId = (ticket, query, criteria) -> criteria.equal(ticket.get("id"), id);
        return byId.and(TicketAccessPolicy.visibleTo(account));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketResponse transition(AccountPrincipal actor, UUID id, TransitionTicketRequest.TargetStatus target) {
        Ticket ticket = visibleTicket(actor, id);
        TicketAccessPolicy.requireTransition(actor, ticket, target);
        TicketStatus previous = ticket.status();
        Instant now = Instant.now();
        try {
            switch (target) {
                case RESOLVED -> ticket.resolve(now);
                case CLOSED -> ticket.close(now);
            }
        } catch (Ticket.StateConflict conflict) {
            throw new ApiProblems.Failure(ApiProblems.Kind.TICKET_STATE_CONFLICT);
        }
        tickets.flush();
        events.save(TicketEvent.statusChanged(ticket, actor.id(), previous));
        return detail(ticket, categories.require(ticket.categoryId()));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TicketHistoryResponse history(AccountPrincipal account, UUID id, TicketPageQuery pagination) {
        requireVisibleTicket(account, id);
        Page<TicketEvent> page = events.findByTicketId(id,
                PageRequest.of(pagination.page(), pagination.size(), HISTORY_ORDER));
        List<TicketHistoryResponse.Item> items = page.isEmpty() ? List.of() : historyItems(page.getContent());
        return new TicketHistoryResponse(items, page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CommentResponse addComment(AccountPrincipal actor, UUID id, CreateCommentRequest request) {
        Ticket ticket = visibleTicket(actor, id);
        TicketAccessPolicy.requireCommenter(actor, ticket);
        DemoContent.comment(request.body());
        if (WorkspaceScope.active() && comments.countByTicketId(id) >= 10)
            throw new ApiProblems.Failure(ApiProblems.Kind.DEMO_LIMIT);
        try {
            ticket.requireOpenForComments();
        } catch (Ticket.StateConflict conflict) {
            throw new ApiProblems.Failure(ApiProblems.Kind.TICKET_STATE_CONFLICT);
        }
        entityManager.lock(ticket, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        Comment comment = Comment.create(ticket.id(), actor.id(), request, Instant.now());
        entityManager.persist(comment);
        entityManager.flush();
        events.save(TicketEvent.commentAdded(comment));
        return CommentResponse.from(comment, accounts.requireSummary(actor.id()));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CommentResponse.Page comments(AccountPrincipal account, UUID id, TicketPageQuery pagination) {
        requireVisibleTicket(account, id);
        Page<Comment> page = comments.findByTicketId(id,
                PageRequest.of(pagination.page(), pagination.size(), COMMENT_ORDER));
        List<CommentResponse> items = List.of();
        if (!page.isEmpty()) {
            Set<UUID> authorIds = new HashSet<>();
            page.forEach(comment -> authorIds.add(comment.authorId()));
            Map<UUID, AccountSummary> summaries = accounts.summaries(authorIds);
            items = page.stream().map(comment -> CommentResponse.from(comment, summaries.get(comment.authorId())))
                    .toList();
        }
        return new CommentResponse.Page(items, page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages());
    }

    private void requireVisibleTicket(AccountPrincipal account, UUID id) {
        if (!tickets.exists(visibleTicketSpec(account, id))) {
            throw new ApiProblems.Failure(ApiProblems.Kind.NOT_FOUND);
        }
    }

    private List<TicketHistoryResponse.Item> historyItems(List<TicketEvent> rows) {
        Set<UUID> accountIds = new HashSet<>();
        for (TicketEvent row : rows) {
            accountIds.add(row.actorId());
            if (row.assigneeId() != null) {
                accountIds.add(row.assigneeId());
            }
        }
        Map<UUID, AccountSummary> summaries = accounts.summaries(accountIds);
        return rows.stream().map(row -> new TicketHistoryResponse.Item(row.id(), row.kind(), row.createdAt(),
                summaries.get(row.actorId()), row.fromStatus(), row.toStatus(),
                row.assigneeId() == null ? null : summaries.get(row.assigneeId()), row.commentId())).toList();
    }

    @Transactional(readOnly = true)
    public TicketSummaryResponse summary(AccountPrincipal account) {
        CriteriaBuilder criteria = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = criteria.createTupleQuery();
        Root<Ticket> root = query.from(Ticket.class);
        Predicate scope = TicketAccessPolicy.visibleTo(account).toPredicate(root, query, criteria);
        query.multiselect(root.get("status").alias("status"), criteria.count(root).alias("count"));
        if (scope != null) {
            query.where(scope);
        }
        query.groupBy(root.get("status"));
        long open = 0;
        long inProgress = 0;
        long resolved = 0;
        long closed = 0;
        for (Tuple row : entityManager.createQuery(query).getResultList()) {
            TicketStatus status = row.get("status", TicketStatus.class);
            long count = row.get("count", Long.class);
            switch (status) {
                case OPEN -> open = count;
                case IN_PROGRESS -> inProgress = count;
                case RESOLVED -> resolved = count;
                case CLOSED -> closed = count;
            }
        }
        return new TicketSummaryResponse(open, inProgress, resolved, closed, open + inProgress + resolved + closed);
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

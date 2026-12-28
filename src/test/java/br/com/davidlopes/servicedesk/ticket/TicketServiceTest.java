package br.com.davidlopes.servicedesk.ticket;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;

import br.com.davidlopes.servicedesk.category.CategoryResponse;
import br.com.davidlopes.servicedesk.category.CategoryService;
import br.com.davidlopes.servicedesk.identity.AccountDirectory;
import br.com.davidlopes.servicedesk.identity.AccountPrincipal;
import br.com.davidlopes.servicedesk.identity.AccountSummary;
import br.com.davidlopes.servicedesk.identity.Role;
import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock TicketRepository tickets;
    @Mock TicketEventRepository events;
    @Mock CategoryService categories;
    @Mock AccountDirectory accounts;
    @Mock CommentRepository comments;
    @Mock EntityManager entityManager;

    private TicketService service;

    @BeforeEach
    void setUp() {
        service = new TicketService(tickets, events, categories, accounts, comments, entityManager);
    }

    @Test
    void openRejectsNonRequesterWithoutTouchingRepositories() {
        AccountPrincipal tech = principal(Role.TECHNICIAN);
        OpenTicketRequest request = new OpenTicketRequest(
                "Printer issue", "Office printer does not respond.", TicketPriority.HIGH, UUID.randomUUID());

        ApiProblems.Failure failure = assertThrows(ApiProblems.Failure.class, () -> service.open(tech, request));

        assertEquals(ApiProblems.Kind.ACCESS_DENIED.name(), failure.getMessage());
        verifyNoInteractions(tickets, events, categories, accounts, comments, entityManager);
    }

    @Test
    void openSavesAndFlushesTicketBeforeRecordingCreatedEvent() {
        AccountPrincipal requester = principal(Role.REQUESTER);
        UUID requesterId = requester.id();
        String requesterName = requester.displayName();
        UUID categoryId = UUID.randomUUID();
        CategoryResponse category = new CategoryResponse(categoryId, "acesso", "Acesso");
        AccountSummary summary = new AccountSummary(requesterId, requesterName);
        when(categories.require(categoryId)).thenReturn(category);
        when(accounts.requireSummary(requesterId)).thenReturn(summary);

        TicketResponse response = service.open(requester, new OpenTicketRequest(
                "Portal access", "Cannot sign in after password change.", TicketPriority.MEDIUM, categoryId));

        assertEquals(TicketStatus.OPEN, response.status());
        assertEquals(category, response.category());
        assertEquals(summary, response.requester());
        InOrder order = inOrder(tickets, events);
        order.verify(tickets).saveAndFlush(any(Ticket.class));
        order.verify(events).save(any(TicketEvent.class));
    }

    @Test
    void assignTranslatesDomainStateConflictWithoutRecordingEvent() {
        AccountPrincipal technician = principal(Role.TECHNICIAN);
        UUID techId = technician.id();
        String techName = technician.displayName();
        Ticket ticket = Ticket.open(UUID.randomUUID(), UUID.randomUUID(), "Already assigned",
                "Ticket already in progress.", TicketPriority.LOW, Instant.now());
        ticket.assign(techId, Instant.now());
        when(tickets.findOne(any(Specification.class))).thenReturn(Optional.of(ticket));
        when(accounts.requireTechnician(techId))
                .thenReturn(new AccountSummary(techId, techName));

        ApiProblems.Failure failure = assertThrows(ApiProblems.Failure.class,
                () -> service.assign(technician, ticket.id(), new AssignTicketRequest(null)));

        assertEquals(ApiProblems.Kind.TICKET_STATE_CONFLICT.name(), failure.getMessage());
        verify(tickets, never()).flush();
        verifyNoInteractions(events);
    }

    @Test
    void addCommentAppliesOptimisticForceIncrementBeforePersistingCommentAndEvent() {
        AccountPrincipal owner = principal(Role.REQUESTER);
        UUID ownerId = owner.id();
        String ownerName = owner.displayName();
        Ticket ticket = Ticket.open(ownerId, UUID.randomUUID(), "VPN timeout",
                "Connection drops after two minutes.", TicketPriority.HIGH, Instant.now());
        when(tickets.findOne(any(Specification.class))).thenReturn(Optional.of(ticket));
        when(accounts.requireSummary(ownerId)).thenReturn(new AccountSummary(ownerId, ownerName));

        CommentResponse response = service.addComment(owner, ticket.id(), new CreateCommentRequest("Logs attached."));

        assertEquals("Logs attached.", response.body());
        InOrder order = inOrder(entityManager, events);
        order.verify(entityManager).lock(ticket, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        order.verify(entityManager).persist(any(Comment.class));
        order.verify(entityManager).flush();
        order.verify(events).save(any(TicketEvent.class));
    }

    @Test
    void addCommentRejectsClosedTicketBeforeLockingOrPersisting() {
        AccountPrincipal owner = principal(Role.REQUESTER);
        Ticket ticket = Ticket.open(owner.id(), UUID.randomUUID(), "Closed request",
                "Already completed request.", TicketPriority.LOW, Instant.now());
        ticket.assign(UUID.randomUUID(), Instant.now());
        ticket.resolve(Instant.now());
        ticket.close(Instant.now());
        when(tickets.findOne(any(Specification.class))).thenReturn(Optional.of(ticket));

        ApiProblems.Failure failure = assertThrows(ApiProblems.Failure.class,
                () -> service.addComment(owner, ticket.id(), new CreateCommentRequest("Late follow-up.")));

        assertEquals(ApiProblems.Kind.TICKET_STATE_CONFLICT.name(), failure.getMessage());
        verifyNoInteractions(entityManager, events);
    }

    @Test
    @SuppressWarnings("unchecked")
    void summaryAggregatesGroupedCountsAndZeroesAbsentStatuses() {
        AccountPrincipal admin = principal(Role.ADMIN);
        CriteriaBuilder criteria = mock(CriteriaBuilder.class);
        CriteriaQuery<Tuple> query = mock(CriteriaQuery.class);
        Root<Ticket> root = mock(Root.class);
        Path<Object> statusPath = mock(Path.class);
        TypedQuery<Tuple> typed = mock(TypedQuery.class);
        Tuple openRow = mock(Tuple.class);
        Tuple resolvedRow = mock(Tuple.class);

        when(entityManager.getCriteriaBuilder()).thenReturn(criteria);
        when(criteria.createTupleQuery()).thenReturn(query);
        when(query.from(Ticket.class)).thenReturn(root);
        when(root.get("status")).thenReturn(statusPath);
        when(criteria.count(root)).thenReturn(mock(jakarta.persistence.criteria.Expression.class));
        when(entityManager.createQuery(query)).thenReturn(typed);
        when(openRow.get("status", TicketStatus.class)).thenReturn(TicketStatus.OPEN);
        when(openRow.get("count", Long.class)).thenReturn(3L);
        when(resolvedRow.get("status", TicketStatus.class)).thenReturn(TicketStatus.RESOLVED);
        when(resolvedRow.get("count", Long.class)).thenReturn(2L);
        when(typed.getResultList()).thenReturn(List.of(openRow, resolvedRow));

        TicketSummaryResponse summary = service.summary(admin);

        assertEquals(new TicketSummaryResponse(3, 0, 2, 0, 5), summary);
        verify(query, never()).where(any(Predicate.class));
        verify(query).groupBy(eq(statusPath));
    }

    private AccountPrincipal principal(Role role) {
        AccountPrincipal account = mock(AccountPrincipal.class);
        lenient().when(account.id()).thenReturn(UUID.randomUUID());
        lenient().when(account.displayName()).thenReturn("Test " + role.name());
        lenient().when(account.role()).thenReturn(role);
        return account;
    }
}

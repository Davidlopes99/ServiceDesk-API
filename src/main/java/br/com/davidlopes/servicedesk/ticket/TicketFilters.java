package br.com.davidlopes.servicedesk.ticket;

import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;

final class TicketFilters {

    private TicketFilters() {
    }

    static Specification<Ticket> matching(TicketListQuery filters) {
        Specification<Ticket> specification = Specification.unrestricted();
        if (filters.status() != null) {
            specification = specification.and((ticket, query, criteria) ->
                    criteria.equal(ticket.get("status"), filters.status()));
        }
        if (filters.priority() != null) {
            specification = specification.and((ticket, query, criteria) ->
                    criteria.equal(ticket.get("priority"), filters.priority()));
        }
        if (filters.categoryId() != null) {
            specification = specification.and((ticket, query, criteria) ->
                    criteria.equal(ticket.get("categoryId"), filters.categoryId()));
        }
        if (filters.q() != null) {
            String pattern = containsPattern(filters.q());
            specification = specification.and((ticket, query, criteria) -> {
                // Use consistent Unicode case comparisons even when PostgreSQL's default collation is C.
                HibernateCriteriaBuilder hibernate = (HibernateCriteriaBuilder) criteria;
                return hibernate.ilike(hibernate.collate(ticket.get("title"), "pg_c_utf8"), pattern, '!');
            });
        }
        return specification;
    }

    static String containsPattern(String text) {
        return "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}

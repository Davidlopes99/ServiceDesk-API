package br.com.davidlopes.servicedesk.ticket;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

record TicketPageQuery(@PositiveOrZero Integer page, @Positive @Max(TicketPageQuery.MAX_SIZE) Integer size) {
    static final int DEFAULT_PAGE = 0;
    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 50;

    TicketPageQuery {
        page = page == null ? DEFAULT_PAGE : page;
        size = size == null ? DEFAULT_SIZE : size;
    }

    @AssertTrue
    public boolean isOffsetWithinLimit() {
        return allowsOffset(page, size);
    }

    static boolean allowsOffset(int page, int size) {
        return (long) page * size <= 10_000;
    }
}

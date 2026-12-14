package br.com.davidlopes.servicedesk.ticket;

import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

record TicketListQuery(
        @PositiveOrZero Integer page,
        @Positive @Max(TicketPageQuery.MAX_SIZE) Integer size,
        @Size(min = 2, max = 100) @Pattern(regexp = "[^\\x00]+") String q,
        TicketStatus status,
        TicketPriority priority,
        UUID categoryId) {

    TicketListQuery {
        page = page == null ? TicketPageQuery.DEFAULT_PAGE : page;
        size = size == null ? TicketPageQuery.DEFAULT_SIZE : size;
    }

    @AssertTrue
    public boolean isOffsetWithinLimit() {
        return TicketPageQuery.allowsOffset(page, size);
    }
}

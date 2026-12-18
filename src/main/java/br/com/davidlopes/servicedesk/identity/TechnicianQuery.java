package br.com.davidlopes.servicedesk.identity;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

record TechnicianQuery(@PositiveOrZero Integer page,
        @Positive @Max(50) Integer size,
        @Size(max = 80) @Pattern(regexp = "[^\\x00]*") String q) {

    TechnicianQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = q == null ? "" : q.strip();
    }

    @AssertTrue
    public boolean isOffsetWithinLimit() {
        return (long) page * size <= 10_000;
    }

    @AssertTrue
    public boolean isSearchValid() {
        return q.isEmpty() || q.length() >= 2;
    }
}

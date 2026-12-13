package br.com.davidlopes.servicedesk.ticket;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketListQueryTest {

    @Test
    void escapesOnlyLikeSpecialCharactersBeforeAddingContainsWildcards() {
        assertEquals("%A!%!_!!B%", TicketFilters.containsPattern("A%_!B"));
    }

    @Test
    void offsetUsesLongMultiplicationAndAcceptsTheBoundary() {
        assertTrue(query(200, 50).isOffsetWithinLimit());
        assertFalse(query(201, 50).isOffsetWithinLimit());
        assertFalse(query(Integer.MAX_VALUE, 50).isOffsetWithinLimit());
    }

    private TicketListQuery query(int page, int size) {
        return new TicketListQuery(page, size, null, null, null, null);
    }
}

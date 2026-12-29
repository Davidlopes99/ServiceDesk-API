package br.com.davidlopes.servicedesk.ticket;

record TicketSummaryResponse(long open, long inProgress, long resolved, long closed, long total) {
}

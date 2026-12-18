package br.com.davidlopes.servicedesk.identity;

import java.util.List;

record TechnicianPage(List<AccountSummary> items, int page, int size, long totalItems, int totalPages) {
}

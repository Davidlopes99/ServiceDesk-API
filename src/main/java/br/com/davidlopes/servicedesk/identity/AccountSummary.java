package br.com.davidlopes.servicedesk.identity;

import java.util.UUID;

public record AccountSummary(UUID id, String displayName) {
}

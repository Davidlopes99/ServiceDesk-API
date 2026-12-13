package br.com.davidlopes.servicedesk.category;

import java.util.UUID;

public record CategoryResponse(UUID id, String slug, String name) {
}

package br.com.davidlopes.servicedesk.identity;

import java.util.UUID;

public record UserResponse(UUID id, String displayName, Role role) {
}

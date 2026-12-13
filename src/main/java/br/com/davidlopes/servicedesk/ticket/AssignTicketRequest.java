package br.com.davidlopes.servicedesk.ticket;

import java.util.UUID;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;
import tools.jackson.databind.node.ObjectNode;

record AssignTicketRequest(UUID assigneeId) {

    static AssignTicketRequest from(ObjectNode body) {
        if (body.isEmpty()) {
            return new AssignTicketRequest(null);
        }
        var value = body.get("assigneeId");
        if (body.size() != 1 || value == null || !value.isString()) {
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
        }
        String id = value.asText();
        try {
            UUID parsed = UUID.fromString(id);
            if (parsed.toString().equalsIgnoreCase(id)) {
                return new AssignTicketRequest(parsed);
            }
        } catch (IllegalArgumentException invalidUuid) {
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
        }
        throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
    }
}

package br.com.davidlopes.servicedesk.ticket;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

record OpenTicketRequest(
        @NotBlank @Size(min = 5, max = 120) @Pattern(regexp = "[^\\x00]+") String title,
        @NotBlank @Size(min = 10, max = 4000) @Pattern(regexp = "[^\\x00]+") String description,
        @NotNull TicketPriority priority,
        @NotNull UUID categoryId) {

    OpenTicketRequest {
        title = title == null ? null : title.strip();
        description = description == null ? null : description.strip();
    }
}

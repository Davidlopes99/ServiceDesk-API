package br.com.davidlopes.servicedesk.ticket;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.davidlopes.servicedesk.identity.AccountPrincipal;
import tools.jackson.databind.node.ObjectNode;

@RestController
@RequestMapping("/api/v1/tickets")
class TicketController {

    private final TicketService service;

    TicketController(TicketService service) {
        this.service = service;
    }

    @PostMapping(consumes = "application/json")
    ResponseEntity<TicketResponse> open(@AuthenticationPrincipal AccountPrincipal account,
            @Valid @RequestBody OpenTicketRequest request) {
        TicketResponse ticket = service.open(account, request);
        return ResponseEntity.created(URI.create("/api/v1/tickets/" + ticket.id())).body(ticket);
    }

    @PostMapping(path = "/{ticketId}/assignments", consumes = "application/json")
    TicketResponse assign(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID ticketId,
            @RequestBody ObjectNode body) {
        return service.assign(account, ticketId, AssignTicketRequest.from(body));
    }

    @PostMapping(path = "/{ticketId}/transitions", consumes = "application/json")
    TicketResponse transition(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID ticketId,
            @Valid @RequestBody TransitionTicketRequest request) {
        return service.transition(account, ticketId, request.targetStatus());
    }

    @GetMapping("/{ticketId}/history")
    TicketHistoryResponse history(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID ticketId,
            @Valid @ParameterObject @ModelAttribute(binding = false) TicketPageQuery pagination) {
        return service.history(account, ticketId, pagination);
    }

    @PostMapping(path = "/{ticketId}/comments", consumes = "application/json")
    ResponseEntity<CommentResponse> addComment(@AuthenticationPrincipal AccountPrincipal account,
            @PathVariable UUID ticketId, @RequestBody ObjectNode body) {
        CommentResponse comment = service.addComment(account, ticketId, CreateCommentRequest.from(body));
        return ResponseEntity.status(201).body(comment);
    }

    @GetMapping("/{ticketId}/comments")
    CommentResponse.Page comments(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID ticketId,
            @Valid @ParameterObject @ModelAttribute(binding = false) TicketPageQuery pagination) {
        return service.comments(account, ticketId, pagination);
    }

    @GetMapping("/summary")
    TicketSummaryResponse summary(@AuthenticationPrincipal AccountPrincipal account) {
        return service.summary(account);
    }

    @GetMapping("/{ticketId}")
    TicketResponse get(@AuthenticationPrincipal AccountPrincipal account, @PathVariable UUID ticketId) {
        return service.get(account, ticketId);
    }

    @GetMapping
    TicketPageResponse list(@AuthenticationPrincipal AccountPrincipal account,
            @Valid @ParameterObject @ModelAttribute(binding = false) TicketListQuery filters) {
        return service.list(account, filters);
    }
}

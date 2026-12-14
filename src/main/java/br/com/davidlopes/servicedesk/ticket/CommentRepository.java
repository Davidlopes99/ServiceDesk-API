package br.com.davidlopes.servicedesk.ticket;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

interface CommentRepository extends Repository<Comment, UUID> {
    Page<Comment> findByTicketId(UUID ticketId, Pageable page);
}

package br.com.davidlopes.servicedesk.ticket;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

interface TicketEventRepository extends Repository<TicketEvent, Long> {

    TicketEvent save(TicketEvent event);

    Page<TicketEvent> findByTicketId(UUID ticketId, Pageable page);
}

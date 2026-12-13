package br.com.davidlopes.servicedesk.ticket;

import org.springframework.data.repository.Repository;

interface TicketEventRepository extends Repository<TicketEvent, Long> {

    TicketEvent save(TicketEvent event);
}

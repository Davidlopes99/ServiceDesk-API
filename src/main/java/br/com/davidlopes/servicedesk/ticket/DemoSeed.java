package br.com.davidlopes.servicedesk.ticket;

import java.util.UUID;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import br.com.davidlopes.servicedesk.identity.AccountPrincipal;
import br.com.davidlopes.servicedesk.identity.DemoAccounts;

@Component
@Profile("local & demo-local & !public-demo & !provision-user")
class DemoSeed implements ApplicationRunner {
    private static final UUID ACCESS = UUID.fromString("3f5a152d-60e1-4fb1-8ef9-3f206ab1082b");
    private final JdbcTemplate jdbc;
    private final DemoAccounts accounts;
    private final TicketService tickets;
    private final Environment environment;

    DemoSeed(JdbcTemplate jdbc, DemoAccounts accounts, TicketService tickets, Environment environment) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.tickets = tickets;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (!"servicedesk_demo".equals(jdbc.queryForObject("SELECT current_schema()", String.class))) {
            throw new IllegalStateException("The seed requires the dedicated servicedesk_demo schema.");
        }
        jdbc.execute("SELECT pg_advisory_xact_lock(1935962209, 8)");
        if (accounts.alreadyProvisioned()) {
            return;
        }
        var people = accounts.provision(environment.getProperty("SERVICEDESK_DEMO_PASSWORD"));
        var requester = people.get(0);
        var secondRequester = people.get(1);
        var technician = people.get(2);
        var secondTechnician = people.get(3);
        var admin = people.get(4);

        UUID open = open(requester, "Demo: portal access request");
        tickets.addComment(requester, open, new CreateCommentRequest("I need access to the practice portal."));

        UUID inProgress = open(secondRequester, "Demo: workstation login");
        tickets.assign(technician, inProgress, new AssignTicketRequest(null));
        tickets.addComment(technician, inProgress, new CreateCommentRequest("I am checking the demo workstation."));

        UUID resolved = open(requester, "Demo: reset access permissions");
        tickets.assign(admin, resolved, new AssignTicketRequest(secondTechnician.id()));
        tickets.transition(secondTechnician, resolved, TransitionTicketRequest.TargetStatus.RESOLVED);
        tickets.addComment(requester, resolved, new CreateCommentRequest("The practice portal is reachable again."));

        UUID closed = open(secondRequester, "Demo: restore test account");
        tickets.assign(secondTechnician, closed, new AssignTicketRequest(null));
        tickets.transition(secondTechnician, closed, TransitionTicketRequest.TargetStatus.RESOLVED);
        tickets.addComment(secondRequester, closed, new CreateCommentRequest("The test account works now."));
        tickets.transition(secondRequester, closed, TransitionTicketRequest.TargetStatus.CLOSED);
    }

    private UUID open(AccountPrincipal requester, String title) {
        return tickets.open(requester, new OpenTicketRequest(title,
                "Fictional issue for the local ServiceDesk walkthrough.", TicketPriority.MEDIUM, ACCESS)).id();
    }
}

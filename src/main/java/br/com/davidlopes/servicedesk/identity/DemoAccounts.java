package br.com.davidlopes.servicedesk.identity;

import java.util.List;

import jakarta.validation.Validator;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local & demo-local & !public-demo & !provision-user")
public class DemoAccounts {
    private record Fixture(String email, String name, Role role) { }

    private static final List<Fixture> FIXTURES = List.of(
            new Fixture("requester-one@servicedesk.invalid", "Demo Requester One", Role.REQUESTER),
            new Fixture("requester-two@servicedesk.invalid", "Demo Requester Two", Role.REQUESTER),
            new Fixture("technician-one@servicedesk.invalid", "Demo Technician One", Role.TECHNICIAN),
            new Fixture("technician-two@servicedesk.invalid", "Demo Technician Two", Role.TECHNICIAN),
            new Fixture("administrator@servicedesk.invalid", "Demo Administrator", Role.ADMIN));

    private final UserRepository users;
    private final RegistrationService registration;
    private final Validator validator;

    DemoAccounts(UserRepository users, RegistrationService registration, Validator validator) {
        this.users = users;
        this.registration = registration;
        this.validator = validator;
    }

    public boolean alreadyProvisioned() {
        var existing = FIXTURES.stream().map(fixture -> users.findByEmail(fixture.email())).toList();
        long present = existing.stream().filter(java.util.Optional::isPresent).count();
        if (present == 0) {
            return false;
        }
        if (present != FIXTURES.size()) {
            throw new IllegalStateException("Incomplete demo identities. Use an empty disposable demo schema.");
        }
        for (int index = 0; index < FIXTURES.size(); index++) {
            if (existing.get(index).orElseThrow().role() != FIXTURES.get(index).role()) {
                throw new IllegalStateException("Unexpected demo account role.");
            }
        }
        return true;
    }

    public List<AccountPrincipal> provision(String password) {
        return FIXTURES.stream().map(fixture -> {
            var request = new RegistrationRequest(fixture.name(), fixture.email(), password);
            if (!validator.validate(request).isEmpty()) {
                throw new IllegalStateException("Set SERVICEDESK_DEMO_PASSWORD with 12 characters and at most 72 UTF-8 bytes.");
            }
            registration.provision(request, fixture.role());
            var principal = new AccountPrincipal(users.findByEmail(fixture.email()).orElseThrow());
            principal.eraseCredentials();
            return principal;
        }).toList();
    }
}

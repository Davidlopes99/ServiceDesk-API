package br.com.davidlopes.servicedesk.identity;

import jakarta.validation.Validator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Component
@Profile("provision-user & !workspace-demo")
class ProvisionAccount implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ProvisionAccount.class);

    private final Environment environment;
    private final RegistrationService registration;
    private final Validator validator;

    ProvisionAccount(Environment environment, RegistrationService registration, Validator validator) {
        this.environment = environment;
        this.registration = registration;
        this.validator = validator;
    }

    @Override
    public void run(ApplicationArguments args) {
        Role role = switch (environment.getProperty("SERVICEDESK_PROVISION_ROLE", "")) {
            case "TECHNICIAN" -> Role.TECHNICIAN;
            case "ADMIN" -> Role.ADMIN;
            default -> throw new IllegalStateException("Informe TECHNICIAN ou ADMIN no provisionamento local.");
        };
        RegistrationRequest request = new RegistrationRequest(
                environment.getProperty("SERVICEDESK_PROVISION_NAME"),
                environment.getProperty("SERVICEDESK_PROVISION_EMAIL"),
                environment.getProperty("SERVICEDESK_PROVISION_PASSWORD"));
        if (!validator.validate(request).isEmpty()) {
            throw new IllegalStateException("Dados inválidos para o provisionamento local.");
        }
        try {
            registration.provision(request, role);
        } catch (ApiProblems.Failure failure) {
            throw new IllegalStateException("Conta já cadastrada. O papel existente foi preservado.");
        }
        LOG.info("Conta local provisionada com papel {}", role);
    }
}

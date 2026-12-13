package br.com.davidlopes.servicedesk.identity;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

@Service
class RegistrationService {

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final boolean registrationEnabled;

    RegistrationService(UserRepository users, PasswordEncoder passwords,
            @Value("${servicedesk.registration.enabled}") boolean registrationEnabled) {
        this.users = users;
        this.passwords = passwords;
        this.registrationEnabled = registrationEnabled;
    }

    @Transactional
    public UserResponse register(RegistrationRequest request) {
        if (!registrationEnabled) {
            throw new ApiProblems.Failure(ApiProblems.Kind.REGISTRATION_DISABLED);
        }
        return createAccount(request, Role.REQUESTER);
    }

    @Transactional
    public UserResponse provision(RegistrationRequest request, Role role) {
        return createAccount(request, role);
    }

    private UserResponse createAccount(RegistrationRequest request, Role role) {
        UUID id = UUID.randomUUID();
        String passwordHash = passwords.encode(request.password());
        int count = users.insertUnlessEmailExists(id, request.email(), request.displayName(), passwordHash, role.name());
        if (count == 0) {
            throw new ApiProblems.Failure(ApiProblems.Kind.EMAIL_UNAVAILABLE);
        }
        return new UserResponse(id, request.displayName(), role);
    }
}

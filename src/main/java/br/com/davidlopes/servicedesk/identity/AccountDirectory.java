package br.com.davidlopes.servicedesk.identity;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountDirectory {

    private final UserRepository users;

    AccountDirectory(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public AccountSummary requireSummary(UUID id) {
        return users.findProjectedById(id)
                .orElseThrow(() -> new IllegalStateException("Conta referenciada não encontrada."));
    }
}

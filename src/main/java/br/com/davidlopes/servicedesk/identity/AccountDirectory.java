package br.com.davidlopes.servicedesk.identity;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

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

    @Transactional(readOnly = true)
    public Map<UUID, AccountSummary> summaries(Collection<UUID> ids) {
        return users.findProjectedByIdIn(ids).stream()
                .collect(Collectors.toMap(AccountSummary::id, Function.identity()));
    }
}

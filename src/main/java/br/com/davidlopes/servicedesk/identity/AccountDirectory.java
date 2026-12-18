package br.com.davidlopes.servicedesk.identity;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import br.com.davidlopes.servicedesk.shared.web.ApiProblems;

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

    @Transactional(readOnly = true)
    public AccountSummary requireTechnician(UUID id) {
        if (id == null) {
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
        }
        var user = users.findAssignmentAccountById(id)
                .orElseThrow(() -> new ApiProblems.Failure(ApiProblems.Kind.NOT_FOUND));
        if (user.role() != Role.TECHNICIAN) {
            throw new ApiProblems.Failure(ApiProblems.Kind.VALIDATION_ERROR);
        }
        return new AccountSummary(user.id(), user.displayName());
    }

    @Transactional(readOnly = true)
    TechnicianPage listTechnicians(AccountPrincipal account, TechnicianQuery query) {
        if (account.role() != Role.ADMIN) {
            throw new ApiProblems.Failure(ApiProblems.Kind.ACCESS_DENIED);
        }
        var result = users.findByRoleAndDisplayNameContainingIgnoreCase(Role.TECHNICIAN, query.q(),
                PageRequest.of(query.page(), query.size(), Sort.by("displayName", "id")));
        return new TechnicianPage(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }
}

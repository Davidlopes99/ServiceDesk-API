package br.com.davidlopes.servicedesk.identity;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface UserRepository extends Repository<User, UUID> {

    Optional<User> findByEmail(String email);

    Optional<AccountSummary> findProjectedById(UUID id);

    Optional<AssignmentAccount> findAssignmentAccountById(UUID id);

    List<AccountSummary> findProjectedByIdIn(Collection<UUID> ids);
    Page<AccountSummary> findByRoleAndDisplayNameContainingIgnoreCase(Role role, String name, Pageable pageable);

    record AssignmentAccount(UUID id, String displayName, Role role) {
    }

    @Modifying
    @Query(value = """
            INSERT INTO users (id, email_normalized, display_name, password_hash, role)
            VALUES (:id, :email, :displayName, :passwordHash, :role)
            ON CONFLICT ON CONSTRAINT users_email_unique DO NOTHING
            """, nativeQuery = true)
    int insertUnlessEmailExists(@Param("id") UUID id, @Param("email") String email,
            @Param("displayName") String displayName, @Param("passwordHash") String passwordHash,
            @Param("role") String role);
}

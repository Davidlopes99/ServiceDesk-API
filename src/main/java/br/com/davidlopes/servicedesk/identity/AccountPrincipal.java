package br.com.davidlopes.servicedesk.identity;

import java.io.Serial;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public final class AccountPrincipal implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String email;
    private final String displayName;
    private final Role role;
    private transient String passwordHash;

    AccountPrincipal(User user) {
        id = user.id();
        email = user.email();
        displayName = user.displayName();
        role = user.role();
        passwordHash = user.passwordHash();
    }

    public UUID id() { return id; }

    public String displayName() { return displayName; }

    public Role role() { return role; }

    @Override
    public String getUsername() { return email; }

    @Override
    public String getPassword() { return passwordHash; }

    @Override
    public List<SimpleGrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}

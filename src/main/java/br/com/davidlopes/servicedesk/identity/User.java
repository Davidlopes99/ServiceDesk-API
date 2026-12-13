package br.com.davidlopes.servicedesk.identity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(name = "email_normalized", length = 254, nullable = false, unique = true)
    private String email;

    @Column(name = "display_name", length = 80, nullable = false)
    private String displayName;

    @Column(name = "password_hash", length = 255, nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private Role role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected User() {
    }

    UUID id() { return id; }
    String email() { return email; }
    String displayName() { return displayName; }
    String passwordHash() { return passwordHash; }
    Role role() { return role; }
}

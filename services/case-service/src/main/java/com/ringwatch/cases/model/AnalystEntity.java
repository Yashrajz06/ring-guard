package com.ringwatch.cases.model;

import com.ringwatch.contracts.domain.AnalystRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "analysts")
public class AnalystEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "email", length = 160, nullable = false, unique = true)
    private String email;

    @Column(name = "display_name", length = 128, nullable = false)
    private String displayName;

    @Column(name = "password_hash", length = 256, nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", length = 32, nullable = false)
    private AnalystRole role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AnalystEntity() {
    }

    public AnalystEntity(
            String id,
            String email,
            String displayName,
            String passwordHash,
            AnalystRole role,
            Instant createdAt
    ) {
        this.id = id;
        this.email = email;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.role = role;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public AnalystRole getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}


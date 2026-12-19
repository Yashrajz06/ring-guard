package com.ringwatch.cases.model;

import com.ringwatch.contracts.domain.AnalystRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Immutable append-only audit log entry (spec §6.4, §9, §12).
 */
@Entity
@Table(name = "audit_log")
public class AuditLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor", length = 160, nullable = false, updatable = false)
    private String actor;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role", length = 32, nullable = false, updatable = false)
    private AnalystRole actorRole;

    @Column(name = "action", length = 64, nullable = false, updatable = false)
    private String action;

    @Column(name = "target", length = 160, nullable = false, updatable = false)
    private String target;

    @Column(name = "details_json", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String detailsJson;

    @Column(name = "at", nullable = false, updatable = false)
    private Instant at;

    protected AuditLogEntity() {
    }

    public AuditLogEntity(
            String actor,
            AnalystRole actorRole,
            String action,
            String target,
            String detailsJson,
            Instant at
    ) {
        this.actor = actor;
        this.actorRole = actorRole;
        this.action = action;
        this.target = target;
        this.detailsJson = detailsJson;
        this.at = at;
    }

    public Long getId() {
        return id;
    }

    public String getActor() {
        return actor;
    }

    public AnalystRole getActorRole() {
        return actorRole;
    }

    public String getAction() {
        return action;
    }

    public String getTarget() {
        return target;
    }

    public String getDetailsJson() {
        return detailsJson;
    }

    public Instant getAt() {
        return at;
    }
}


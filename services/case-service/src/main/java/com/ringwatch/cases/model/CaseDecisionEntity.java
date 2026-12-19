package com.ringwatch.cases.model;

import com.ringwatch.contracts.domain.Decision;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "decisions")
public class CaseDecisionEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "case_id", length = 64, nullable = false)
    private String caseId;

    @Column(name = "alert_id", length = 64, nullable = false)
    private String alertId;

    @Column(name = "cluster_id", length = 64, nullable = false)
    private String clusterId;

    @Column(name = "analyst_id", length = 64, nullable = false)
    private String analystId;

    @Column(name = "analyst_email", length = 160, nullable = false)
    private String analystEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", length = 32, nullable = false)
    private Decision decision;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;

    @Column(name = "entity_ids_json", columnDefinition = "TEXT", nullable = false)
    private String entityIdsJson;

    @Column(name = "reason_codes_json", columnDefinition = "TEXT", nullable = false)
    private String reasonCodesJson;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;

    protected CaseDecisionEntity() {
    }

    public CaseDecisionEntity(
            String id,
            String caseId,
            String alertId,
            String clusterId,
            String analystId,
            String analystEmail,
            Decision decision,
            String note,
            String entityIdsJson,
            String reasonCodesJson,
            Instant decidedAt
    ) {
        this.id = id;
        this.caseId = caseId;
        this.alertId = alertId;
        this.clusterId = clusterId;
        this.analystId = analystId;
        this.analystEmail = analystEmail;
        this.decision = decision;
        this.note = note;
        this.entityIdsJson = entityIdsJson;
        this.reasonCodesJson = reasonCodesJson;
        this.decidedAt = decidedAt;
    }

    public String getId() {
        return id;
    }

    public String getCaseId() {
        return caseId;
    }

    public String getAlertId() {
        return alertId;
    }

    public String getClusterId() {
        return clusterId;
    }

    public String getAnalystId() {
        return analystId;
    }

    public String getAnalystEmail() {
        return analystEmail;
    }

    public Decision getDecision() {
        return decision;
    }

    public String getNote() {
        return note;
    }

    public String getEntityIdsJson() {
        return entityIdsJson;
    }

    public String getReasonCodesJson() {
        return reasonCodesJson;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}


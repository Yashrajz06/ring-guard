package com.ringwatch.scoring.model;

import com.ringwatch.contracts.domain.EntityType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "entity_risk")
public class EntityRiskEntity {

    @Id
    @Column(name = "entity_id", length = 160, nullable = false)
    private String entityId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", length = 32, nullable = false)
    private EntityType entityType;

    @Column(name = "risk", nullable = false)
    private double risk;

    @Column(name = "source", length = 128, nullable = false)
    private String source;

    @Column(name = "hop_depth", nullable = false)
    private int hopDepth;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected EntityRiskEntity() {
    }

    public EntityRiskEntity(
            String entityId,
            EntityType entityType,
            double risk,
            String source,
            int hopDepth,
            Instant updatedAt
    ) {
        this.entityId = entityId;
        this.entityType = entityType;
        this.risk = risk;
        this.source = source;
        this.hopDepth = hopDepth;
        this.updatedAt = updatedAt;
    }

    public String getEntityId() {
        return entityId;
    }

    public EntityType getEntityType() {
        return entityType;
    }

    public double getRisk() {
        return risk;
    }

    public void setRisk(double risk) {
        this.risk = risk;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public int getHopDepth() {
        return hopDepth;
    }

    public void setHopDepth(int hopDepth) {
        this.hopDepth = hopDepth;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}


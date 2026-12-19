package com.ringwatch.scoring.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "pattern_weights")
public class PatternWeightEntity {

    @Id
    @Column(name = "reason_code", length = 64, nullable = false)
    private String reasonCode;

    @Column(name = "base_weight", nullable = false)
    private double baseWeight;

    @Column(name = "multiplier", nullable = false)
    private double multiplier;

    @Column(name = "dismissal_count", nullable = false)
    private long dismissalCount;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PatternWeightEntity() {
    }

    public PatternWeightEntity(
            String reasonCode,
            double baseWeight,
            double multiplier,
            long dismissalCount,
            Instant updatedAt
    ) {
        this.reasonCode = reasonCode;
        this.baseWeight = baseWeight;
        this.multiplier = multiplier;
        this.dismissalCount = dismissalCount;
        this.updatedAt = updatedAt;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public double getBaseWeight() {
        return baseWeight;
    }

    public void setBaseWeight(double baseWeight) {
        this.baseWeight = baseWeight;
    }

    public double getMultiplier() {
        return multiplier;
    }

    public void setMultiplier(double multiplier) {
        this.multiplier = multiplier;
    }

    public long getDismissalCount() {
        return dismissalCount;
    }

    public void setDismissalCount(long dismissalCount) {
        this.dismissalCount = dismissalCount;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}


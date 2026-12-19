package com.ringwatch.graphbuilder.model;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.domain.EdgeStrength;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "edges")
public class GraphEdgeRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", length = 160, nullable = false)
    private String accountId;

    @Column(name = "identifier_id", length = 160, nullable = false)
    private String identifierId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", length = 32, nullable = false)
    private EntityType type;

    @Column(name = "first_seen", nullable = false)
    private Instant firstSeen;

    @Column(name = "last_seen", nullable = false)
    private Instant lastSeen;

    @Column(name = "hit_count", nullable = false)
    private long hitCount;

    @Column(name = "weight", nullable = false)
    private double weight;

    @Enumerated(EnumType.STRING)
    @Column(name = "strength", length = 32, nullable = false)
    private EdgeStrength strength;

    protected GraphEdgeRecord() {
    }

    public GraphEdgeRecord(
            String accountId,
            String identifierId,
            EntityType type,
            Instant firstSeen,
            Instant lastSeen,
            long hitCount,
            double weight,
            EdgeStrength strength
    ) {
        this.accountId = accountId;
        this.identifierId = identifierId;
        this.type = type;
        this.firstSeen = firstSeen;
        this.lastSeen = lastSeen;
        this.hitCount = hitCount;
        this.weight = weight;
        this.strength = strength;
    }

    public Long getId() {
        return id;
    }

    public String getAccountId() {
        return accountId;
    }

    public String getIdentifierId() {
        return identifierId;
    }

    public EntityType getType() {
        return type;
    }

    public Instant getFirstSeen() {
        return firstSeen;
    }

    public void setFirstSeen(Instant firstSeen) {
        this.firstSeen = firstSeen;
    }

    public Instant getLastSeen() {
        return lastSeen;
    }

    public void setLastSeen(Instant lastSeen) {
        this.lastSeen = lastSeen;
    }

    public long getHitCount() {
        return hitCount;
    }

    public void setHitCount(long hitCount) {
        this.hitCount = hitCount;
    }

    public double getWeight() {
        return weight;
    }

    public void setWeight(double weight) {
        this.weight = weight;
    }

    public EdgeStrength getStrength() {
        return strength;
    }

    public void setStrength(EdgeStrength strength) {
        this.strength = strength;
    }
}


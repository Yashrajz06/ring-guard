package com.ringwatch.simulator.model;

import com.ringwatch.simulator.domain.HardNegativeType;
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
@Table(name = "ground_truth_hard_negatives")
public class GroundTruthHardNegativeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scenario_id", length = 64, nullable = false)
    private String scenarioId;

    @Column(name = "group_id", length = 64, nullable = false)
    private String groupId;

    @Enumerated(EnumType.STRING)
    @Column(name = "negative_type", length = 64, nullable = false)
    private HardNegativeType negativeType;

    @Column(name = "account_count", nullable = false)
    private int accountCount;

    @Column(name = "account_ids_json", columnDefinition = "TEXT", nullable = false)
    private String accountIdsJson;

    @Column(name = "shared_identifiers_json", columnDefinition = "TEXT", nullable = false)
    private String sharedIdentifiersJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected GroundTruthHardNegativeEntity() {
    }

    public GroundTruthHardNegativeEntity(
            String scenarioId,
            String groupId,
            HardNegativeType negativeType,
            int accountCount,
            String accountIdsJson,
            String sharedIdentifiersJson,
            Instant createdAt
    ) {
        this.scenarioId = scenarioId;
        this.groupId = groupId;
        this.negativeType = negativeType;
        this.accountCount = accountCount;
        this.accountIdsJson = accountIdsJson;
        this.sharedIdentifiersJson = sharedIdentifiersJson;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getScenarioId() {
        return scenarioId;
    }

    public String getGroupId() {
        return groupId;
    }

    public HardNegativeType getNegativeType() {
        return negativeType;
    }

    public int getAccountCount() {
        return accountCount;
    }

    public String getAccountIdsJson() {
        return accountIdsJson;
    }

    public String getSharedIdentifiersJson() {
        return sharedIdentifiersJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}


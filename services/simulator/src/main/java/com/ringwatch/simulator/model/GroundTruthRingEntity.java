package com.ringwatch.simulator.model;

import com.ringwatch.simulator.domain.FraudPattern;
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
@Table(name = "ground_truth_rings")
public class GroundTruthRingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scenario_id", length = 64, nullable = false)
    private String scenarioId;

    @Column(name = "ring_id", length = 64, nullable = false)
    private String ringId;

    @Enumerated(EnumType.STRING)
    @Column(name = "pattern", length = 64, nullable = false)
    private FraudPattern pattern;

    @Column(name = "account_count", nullable = false)
    private int accountCount;

    @Column(name = "account_ids_json", columnDefinition = "TEXT", nullable = false)
    private String accountIdsJson;

    @Column(name = "shared_identifiers_json", columnDefinition = "TEXT", nullable = false)
    private String sharedIdentifiersJson;

    @Column(name = "completion_event_id", length = 128, nullable = false)
    private String completionEventId;

    @Column(name = "injected_at", nullable = false)
    private Instant injectedAt;

    @Column(name = "pattern_completed_at", nullable = false)
    private Instant patternCompletedAt;

    protected GroundTruthRingEntity() {
    }

    public GroundTruthRingEntity(
            String scenarioId,
            String ringId,
            FraudPattern pattern,
            int accountCount,
            String accountIdsJson,
            String sharedIdentifiersJson,
            String completionEventId,
            Instant injectedAt,
            Instant patternCompletedAt
    ) {
        this.scenarioId = scenarioId;
        this.ringId = ringId;
        this.pattern = pattern;
        this.accountCount = accountCount;
        this.accountIdsJson = accountIdsJson;
        this.sharedIdentifiersJson = sharedIdentifiersJson;
        this.completionEventId = completionEventId;
        this.injectedAt = injectedAt;
        this.patternCompletedAt = patternCompletedAt;
    }

    public Long getId() {
        return id;
    }

    public String getScenarioId() {
        return scenarioId;
    }

    public String getRingId() {
        return ringId;
    }

    public FraudPattern getPattern() {
        return pattern;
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

    public String getCompletionEventId() {
        return completionEventId;
    }

    public Instant getInjectedAt() {
        return injectedAt;
    }

    public Instant getPatternCompletedAt() {
        return patternCompletedAt;
    }
}


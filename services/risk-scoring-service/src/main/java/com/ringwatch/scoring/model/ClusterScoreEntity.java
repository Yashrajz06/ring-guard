package com.ringwatch.scoring.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "cluster_scores")
public class ClusterScoreEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cluster_id", length = 64, nullable = false)
    private String clusterId;

    @Column(name = "graph_version", nullable = false)
    private long graphVersion;

    @Column(name = "score", nullable = false)
    private double score;

    @Column(name = "threshold", nullable = false)
    private double threshold;

    @Column(name = "alert_raised", nullable = false)
    private boolean alertRaised;

    @Column(name = "account_count", nullable = false)
    private int accountCount;

    @Column(name = "features_json", columnDefinition = "TEXT", nullable = false)
    private String featuresJson;

    @Column(name = "explanation_json", columnDefinition = "TEXT", nullable = false)
    private String explanationJson;

    @Column(name = "triggering_event_id", length = 128)
    private String triggeringEventId;

    @Column(name = "triggering_event_received_at")
    private Instant triggeringEventReceivedAt;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    protected ClusterScoreEntity() {
    }

    public ClusterScoreEntity(
            String clusterId,
            long graphVersion,
            double score,
            double threshold,
            boolean alertRaised,
            int accountCount,
            String featuresJson,
            String explanationJson,
            String triggeringEventId,
            Instant triggeringEventReceivedAt,
            Instant computedAt
    ) {
        this.clusterId = clusterId;
        this.graphVersion = graphVersion;
        this.score = score;
        this.threshold = threshold;
        this.alertRaised = alertRaised;
        this.accountCount = accountCount;
        this.featuresJson = featuresJson;
        this.explanationJson = explanationJson;
        this.triggeringEventId = triggeringEventId;
        this.triggeringEventReceivedAt = triggeringEventReceivedAt;
        this.computedAt = computedAt;
    }

    public Long getId() {
        return id;
    }

    public String getClusterId() {
        return clusterId;
    }

    public long getGraphVersion() {
        return graphVersion;
    }

    public double getScore() {
        return score;
    }

    public double getThreshold() {
        return threshold;
    }

    public boolean isAlertRaised() {
        return alertRaised;
    }

    public int getAccountCount() {
        return accountCount;
    }

    public String getFeaturesJson() {
        return featuresJson;
    }

    public String getExplanationJson() {
        return explanationJson;
    }

    public String getTriggeringEventId() {
        return triggeringEventId;
    }

    public Instant getTriggeringEventReceivedAt() {
        return triggeringEventReceivedAt;
    }

    public Instant getComputedAt() {
        return computedAt;
    }
}


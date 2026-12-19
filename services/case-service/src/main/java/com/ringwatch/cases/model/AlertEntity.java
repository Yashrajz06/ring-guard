package com.ringwatch.cases.model;

import com.ringwatch.cases.domain.AlertPriority;
import com.ringwatch.cases.domain.AlertStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "alerts")
public class AlertEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "event_id", length = 128, nullable = false, unique = true)
    private String eventId;

    @Column(name = "cluster_id", length = 64, nullable = false)
    private String clusterId;

    @Column(name = "score", nullable = false)
    private double score;

    @Column(name = "threshold", nullable = false)
    private double threshold;

    @Column(name = "account_count", nullable = false)
    private int accountCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", length = 32, nullable = false)
    private AlertPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private AlertStatus status;

    @Column(name = "top_reasons_json", columnDefinition = "TEXT", nullable = false)
    private String topReasonsJson;

    @Column(name = "triggering_event_id", length = 128)
    private String triggeringEventId;

    @Column(name = "triggering_event_received_at")
    private Instant triggeringEventReceivedAt;

    @Column(name = "event_to_alert_latency_ms")
    private Long eventToAlertLatencyMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AlertEntity() {
    }

    public AlertEntity(
            String id,
            String eventId,
            String clusterId,
            double score,
            double threshold,
            int accountCount,
            AlertPriority priority,
            AlertStatus status,
            String topReasonsJson,
            String triggeringEventId,
            Instant triggeringEventReceivedAt,
            Long eventToAlertLatencyMs,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.eventId = eventId;
        this.clusterId = clusterId;
        this.score = score;
        this.threshold = threshold;
        this.accountCount = accountCount;
        this.priority = priority;
        this.status = status;
        this.topReasonsJson = topReasonsJson;
        this.triggeringEventId = triggeringEventId;
        this.triggeringEventReceivedAt = triggeringEventReceivedAt;
        this.eventToAlertLatencyMs = eventToAlertLatencyMs;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getClusterId() {
        return clusterId;
    }

    public double getScore() {
        return score;
    }

    public void setScore(double score) {
        this.score = score;
    }

    public double getThreshold() {
        return threshold;
    }

    public int getAccountCount() {
        return accountCount;
    }

    public void setAccountCount(int accountCount) {
        this.accountCount = accountCount;
    }

    public AlertPriority getPriority() {
        return priority;
    }

    public void setPriority(AlertPriority priority) {
        this.priority = priority;
    }

    public AlertStatus getStatus() {
        return status;
    }

    public void setStatus(AlertStatus status) {
        this.status = status;
    }

    public String getTopReasonsJson() {
        return topReasonsJson;
    }

    public void setTopReasonsJson(String topReasonsJson) {
        this.topReasonsJson = topReasonsJson;
    }

    public String getTriggeringEventId() {
        return triggeringEventId;
    }

    public Instant getTriggeringEventReceivedAt() {
        return triggeringEventReceivedAt;
    }

    public Long getEventToAlertLatencyMs() {
        return eventToAlertLatencyMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}


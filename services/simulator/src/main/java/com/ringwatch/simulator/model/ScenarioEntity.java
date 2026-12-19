package com.ringwatch.simulator.model;

import com.ringwatch.simulator.domain.DeliveryMode;
import com.ringwatch.simulator.domain.ScenarioStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "scenarios")
public class ScenarioEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "seed", nullable = false)
    private long seed;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private ScenarioStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_mode", length = 32, nullable = false)
    private DeliveryMode deliveryMode;

    @Column(name = "events_per_second", nullable = false)
    private int eventsPerSecond;

    @Column(name = "total_planned_events", nullable = false)
    private int totalPlannedEvents;

    @Column(name = "events_emitted", nullable = false)
    private int eventsEmitted;

    @Column(name = "events_failed", nullable = false)
    private int eventsFailed;

    @Column(name = "config_json", columnDefinition = "TEXT", nullable = false)
    private String configJson;

    @Column(name = "error_message", length = 1024)
    private String errorMessage;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected ScenarioEntity() {
    }

    public ScenarioEntity(
            String id,
            long seed,
            ScenarioStatus status,
            DeliveryMode deliveryMode,
            int eventsPerSecond,
            int totalPlannedEvents,
            String configJson,
            Instant startedAt
    ) {
        this.id = id;
        this.seed = seed;
        this.status = status;
        this.deliveryMode = deliveryMode;
        this.eventsPerSecond = eventsPerSecond;
        this.totalPlannedEvents = totalPlannedEvents;
        this.configJson = configJson;
        this.startedAt = startedAt;
    }

    public String getId() {
        return id;
    }

    public long getSeed() {
        return seed;
    }

    public ScenarioStatus getStatus() {
        return status;
    }

    public void setStatus(ScenarioStatus status) {
        this.status = status;
    }

    public DeliveryMode getDeliveryMode() {
        return deliveryMode;
    }

    public int getEventsPerSecond() {
        return eventsPerSecond;
    }

    public int getTotalPlannedEvents() {
        return totalPlannedEvents;
    }

    public int getEventsEmitted() {
        return eventsEmitted;
    }

    public void setEventsEmitted(int eventsEmitted) {
        this.eventsEmitted = eventsEmitted;
    }

    public int getEventsFailed() {
        return eventsFailed;
    }

    public void setEventsFailed(int eventsFailed) {
        this.eventsFailed = eventsFailed;
    }

    public String getConfigJson() {
        return configJson;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
    }
}


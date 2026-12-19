package com.ringwatch.scoring.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "processed_scoring_events")
public class ProcessedScoringEventEntity {

    @Id
    @Column(name = "event_id", length = 128, nullable = false)
    private String eventId;

    @Column(name = "source_topic", length = 128, nullable = false)
    private String sourceTopic;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected ProcessedScoringEventEntity() {
    }

    public ProcessedScoringEventEntity(String eventId, String sourceTopic, Instant processedAt) {
        this.eventId = eventId;
        this.sourceTopic = sourceTopic;
        this.processedAt = processedAt;
    }

    public String getEventId() {
        return eventId;
    }

    public String getSourceTopic() {
        return sourceTopic;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}


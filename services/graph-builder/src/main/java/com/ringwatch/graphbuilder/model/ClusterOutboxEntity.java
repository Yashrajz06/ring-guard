package com.ringwatch.graphbuilder.model;

import com.ringwatch.contracts.event.ClusterChanged;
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
@Table(name = "cluster_outbox")
public class ClusterOutboxEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", length = 128, nullable = false, unique = true)
    private String eventId;

    @Column(name = "cluster_id", length = 64, nullable = false)
    private String clusterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", length = 32, nullable = false)
    private ClusterChanged.ChangeType changeType;

    @Column(name = "graph_version", nullable = false)
    private long graphVersion;

    @Column(name = "topic", length = 128, nullable = false)
    private String topic;

    @Column(name = "payload_json", columnDefinition = "TEXT", nullable = false)
    private String payloadJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected ClusterOutboxEntity() {
    }

    public ClusterOutboxEntity(
            String eventId,
            String clusterId,
            ClusterChanged.ChangeType changeType,
            long graphVersion,
            String topic,
            String payloadJson,
            Instant createdAt
    ) {
        this.eventId = eventId;
        this.clusterId = clusterId;
        this.changeType = changeType;
        this.graphVersion = graphVersion;
        this.topic = topic;
        this.payloadJson = payloadJson;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getClusterId() {
        return clusterId;
    }

    public ClusterChanged.ChangeType getChangeType() {
        return changeType;
    }

    public long getGraphVersion() {
        return graphVersion;
    }

    public String getTopic() {
        return topic;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }
}


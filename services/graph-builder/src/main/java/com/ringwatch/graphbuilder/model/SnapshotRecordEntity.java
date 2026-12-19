package com.ringwatch.graphbuilder.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "snapshots")
public class SnapshotRecordEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "s3_key", length = 512, nullable = false)
    private String s3Key;

    @Column(name = "kafka_offset", nullable = false)
    private long kafkaOffset;

    @Column(name = "graph_version", nullable = false)
    private long graphVersion;

    @Column(name = "node_count", nullable = false)
    private int nodeCount;

    @Column(name = "edge_count", nullable = false)
    private int edgeCount;

    @Column(name = "cluster_count", nullable = false)
    private int clusterCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SnapshotRecordEntity() {
    }

    public SnapshotRecordEntity(
            String s3Key,
            long kafkaOffset,
            long graphVersion,
            int nodeCount,
            int edgeCount,
            int clusterCount,
            Instant createdAt
    ) {
        this.s3Key = s3Key;
        this.kafkaOffset = kafkaOffset;
        this.graphVersion = graphVersion;
        this.nodeCount = nodeCount;
        this.edgeCount = edgeCount;
        this.clusterCount = clusterCount;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getS3Key() {
        return s3Key;
    }

    public long getKafkaOffset() {
        return kafkaOffset;
    }

    public long getGraphVersion() {
        return graphVersion;
    }

    public int getNodeCount() {
        return nodeCount;
    }

    public int getEdgeCount() {
        return edgeCount;
    }

    public int getClusterCount() {
        return clusterCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}


package com.ringwatch.graphbuilder.model;

import com.ringwatch.graphbuilder.domain.ClusterStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "clusters")
public class ClusterRecordEntity {

    @Id
    @Column(name = "cluster_id", length = 64, nullable = false)
    private String clusterId;

    @Column(name = "size", nullable = false)
    private int size;

    @Column(name = "account_count", nullable = false)
    private int accountCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private ClusterStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ClusterRecordEntity() {
    }

    public ClusterRecordEntity(
            String clusterId,
            int size,
            int accountCount,
            ClusterStatus status,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.clusterId = clusterId;
        this.size = size;
        this.accountCount = accountCount;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getClusterId() {
        return clusterId;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }

    public int getAccountCount() {
        return accountCount;
    }

    public void setAccountCount(int accountCount) {
        this.accountCount = accountCount;
    }

    public ClusterStatus getStatus() {
        return status;
    }

    public void setStatus(ClusterStatus status) {
        this.status = status;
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


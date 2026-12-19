package com.ringwatch.graphbuilder.model;

import com.ringwatch.contracts.domain.EntityType;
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
@Table(name = "cluster_members")
public class ClusterMemberEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cluster_id", length = 64, nullable = false)
    private String clusterId;

    @Column(name = "entity_id", length = 160, nullable = false)
    private String entityId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", length = 32, nullable = false)
    private EntityType entityType;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    protected ClusterMemberEntity() {
    }

    public ClusterMemberEntity(String clusterId, String entityId, EntityType entityType, Instant joinedAt) {
        this.clusterId = clusterId;
        this.entityId = entityId;
        this.entityType = entityType;
        this.joinedAt = joinedAt;
    }

    public Long getId() {
        return id;
    }

    public String getClusterId() {
        return clusterId;
    }

    public String getEntityId() {
        return entityId;
    }

    public EntityType getEntityType() {
        return entityType;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}


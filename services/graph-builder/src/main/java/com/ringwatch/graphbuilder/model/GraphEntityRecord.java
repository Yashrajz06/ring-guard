package com.ringwatch.graphbuilder.model;

import com.ringwatch.contracts.domain.EntityType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "entities")
public class GraphEntityRecord {

    @Id
    @Column(name = "id", length = 160, nullable = false)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", length = 32, nullable = false)
    private EntityType type;

    @Column(name = "value_hash", length = 128, nullable = false)
    private String valueHash;

    @Column(name = "first_seen", nullable = false)
    private Instant firstSeen;

    @Column(name = "last_seen", nullable = false)
    private Instant lastSeen;

    @Column(name = "degree", nullable = false)
    private int degree;

    @Column(name = "is_supernode", nullable = false)
    private boolean supernode;

    protected GraphEntityRecord() {
    }

    public GraphEntityRecord(
            String id,
            EntityType type,
            String valueHash,
            Instant firstSeen,
            Instant lastSeen,
            int degree,
            boolean supernode
    ) {
        this.id = id;
        this.type = type;
        this.valueHash = valueHash;
        this.firstSeen = firstSeen;
        this.lastSeen = lastSeen;
        this.degree = degree;
        this.supernode = supernode;
    }

    public String getId() {
        return id;
    }

    public EntityType getType() {
        return type;
    }

    public String getValueHash() {
        return valueHash;
    }

    public Instant getFirstSeen() {
        return firstSeen;
    }

    public void setFirstSeen(Instant firstSeen) {
        this.firstSeen = firstSeen;
    }

    public Instant getLastSeen() {
        return lastSeen;
    }

    public void setLastSeen(Instant lastSeen) {
        this.lastSeen = lastSeen;
    }

    public int getDegree() {
        return degree;
    }

    public void setDegree(int degree) {
        this.degree = degree;
    }

    public boolean isSupernode() {
        return supernode;
    }

    public void setSupernode(boolean supernode) {
        this.supernode = supernode;
    }
}


package com.ringwatch.graphcore.model;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.domain.EdgeStrength;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable view of a bipartite {@code ACCOUNT <-> IDENTIFIER} edge (spec §8.1, §8.2).
 *
 * @param key       bipartite endpoints
 * @param firstSeen earliest {@code occurredAt} observed on this edge ({@code min} semantics)
 * @param lastSeen  latest {@code occurredAt} observed on this edge ({@code max} semantics)
 * @param count     distinct accepted events linking this account and identifier
 * @param weight    computed IDF-style weight
 * @param strength  {@link EdgeStrength#STRONG} if eligible to merge clusters, else {@link EdgeStrength#SUPPORTING}
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record GraphEdge(
        EdgeKey key,
        Instant firstSeen,
        Instant lastSeen,
        long count,
        double weight,
        EdgeStrength strength
) {
    public GraphEdge {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(firstSeen, "firstSeen");
        Objects.requireNonNull(lastSeen, "lastSeen");
        Objects.requireNonNull(strength, "strength");
        if (count < 1) {
            throw new IllegalArgumentException("count must be >= 1");
        }
        if (weight < 0.0 || Double.isNaN(weight)) {
            throw new IllegalArgumentException("weight must be >= 0.0");
        }
    }

    public EntityId account() {
        return key.account();
    }

    public EntityId identifier() {
        return key.identifier();
    }

    public EntityType identifierType() {
        return key.identifier().type();
    }
}


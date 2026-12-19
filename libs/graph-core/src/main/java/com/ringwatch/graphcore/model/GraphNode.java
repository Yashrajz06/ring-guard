package com.ringwatch.graphcore.model;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable view of a vertex in the entity graph (spec §8.1, §9).
 *
 * @param id        canonical typed node identifier
 * @param firstSeen earliest event time ({@code min} semantics)
 * @param lastSeen  latest event time ({@code max} semantics)
 * @param degree    number of active incident edges (distinct accounts for an identifier)
 * @param supernode {@code true} if this is an identifier whose degree exceeded {@code supernodeDegreeCap}
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record GraphNode(
        EntityId id,
        Instant firstSeen,
        Instant lastSeen,
        int degree,
        boolean supernode
) {
    public GraphNode {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(firstSeen, "firstSeen");
        Objects.requireNonNull(lastSeen, "lastSeen");
        if (degree < 0) {
            throw new IllegalArgumentException("degree must be >= 0");
        }
        if (supernode && id.isAccount()) {
            throw new IllegalArgumentException("ACCOUNT nodes cannot be marked as supernodes");
        }
    }
}


package com.ringwatch.graphcore.model;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Serializable point-in-time state of {@link com.ringwatch.graphcore.service.FraudGraphEngine}
 * for S3 snapshot persistence and deterministic Kafka replay recovery (spec §8.8).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record GraphSnapshot(
        int schemaVersion,
        long graphVersion,
        long nextClusterSequence,
        Instant maxEventTimeSeen,
        List<GraphNode> nodes,
        List<GraphEdge> edges,
        Map<EntityId, EntityId> unionFindParents,
        List<ClusterRecord> clusters,
        List<String> recentEventIds
) {
    public static final int CURRENT_VERSION = 1;

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ClusterRecord(
            String clusterId,
            EntityId root,
            int size,
            int accountCount,
            Instant createdAt,
            Instant updatedAt
    ) {
        public ClusterRecord {
            Objects.requireNonNull(clusterId, "clusterId");
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(createdAt, "createdAt");
            Objects.requireNonNull(updatedAt, "updatedAt");
        }
    }

    public GraphSnapshot {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
        unionFindParents = unionFindParents == null ? Map.of() : Map.copyOf(unionFindParents);
        clusters = clusters == null ? List.of() : List.copyOf(clusters);
        recentEventIds = recentEventIds == null ? List.of() : List.copyOf(recentEventIds);
    }
}


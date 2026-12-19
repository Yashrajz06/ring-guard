package com.ringwatch.graphcore.model;

import com.ringwatch.graphcore.domain.EdgeStrength;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Immutable view of an active fraud-candidate cluster (spec §8.3, §8.4, §8.6).
 *
 * @param clusterId  stable identifier (e.g. {@code cl_000001})
 * @param members    all vertices in the union-find component (accounts + strong-edge identifiers)
 * @param accountIds raw account IDs belonging to this cluster
 * @param edges      all active edges incident to cluster accounts (both {@code STRONG} and {@code SUPPORTING})
 * @param createdAt  event time when the cluster first formed
 * @param updatedAt  event time of the latest change to the cluster
 */
public record ClusterView(
        String clusterId,
        Set<EntityId> members,
        Set<String> accountIds,
        List<GraphEdge> edges,
        Instant createdAt,
        Instant updatedAt
) {
    public ClusterView {
        Objects.requireNonNull(clusterId, "clusterId");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        members = Collections.unmodifiableSequencedSet(new TreeSet<>(members));
        accountIds = Collections.unmodifiableSequencedSet(new TreeSet<>(accountIds));
        edges = List.copyOf(edges);
    }

    public int size() {
        return members.size();
    }

    public int accountCount() {
        return accountIds.size();
    }

    public List<GraphEdge> strongEdges() {
        return edges.stream()
                .filter(e -> e.strength() == EdgeStrength.STRONG)
                .toList();
    }

    public List<GraphEdge> supportingEdges() {
        return edges.stream()
                .filter(e -> e.strength() == EdgeStrength.SUPPORTING)
                .toList();
    }
}

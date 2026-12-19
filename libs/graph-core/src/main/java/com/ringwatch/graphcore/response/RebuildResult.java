package com.ringwatch.graphcore.response;

import com.ringwatch.contracts.event.ClusterChanged;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Outcome of a periodic connected-components rebuild over non-expired strong edges (spec §8.3).
 */
public record RebuildResult(
        Instant referenceTime,
        int prunedEdgeCount,
        int prunedNodeCount,
        int activeClusterCount,
        long graphVersion,
        List<ClusterChanged> clusterChanges
) {
    public RebuildResult {
        Objects.requireNonNull(referenceTime, "referenceTime");
        clusterChanges = clusterChanges == null ? List.of() : List.copyOf(clusterChanges);
    }
}


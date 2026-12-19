package com.ringwatch.graphbuilder.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.event.ClusterChanged;

import java.time.Instant;
import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record RebuildResponse(
        Instant referenceTime,
        int prunedEdgeCount,
        int prunedNodeCount,
        int activeClusterCount,
        long graphVersion,
        List<ClusterChanged> clusterChanges
) {
}


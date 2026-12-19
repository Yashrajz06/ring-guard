package com.ringwatch.scoring.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.domain.EdgeStrength;

import java.time.Instant;
import java.util.List;

/**
 * Client-side representation of Graph Builder's {@code GET /v1/clusters/{id}/graph} payload.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record GraphSubgraphPayload(
        String clusterId,
        int totalClusterNodes,
        int totalClusterEdges,
        int maxNodesApplied,
        boolean truncated,
        List<SubgraphNode> nodes,
        List<SubgraphEdge> edges
) {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record SubgraphNode(
            String id,
            EntityType type,
            String value,
            String label,
            int degree,
            boolean supernode,
            boolean inCoreCluster,
            Instant firstSeen,
            Instant lastSeen
    ) {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record SubgraphEdge(
            String source,
            String target,
            EntityType identifierType,
            double weight,
            long count,
            EdgeStrength strength,
            Instant firstSeen,
            Instant lastSeen
    ) {
    }
}


package com.ringwatch.graphbuilder.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.domain.EdgeStrength;

import java.time.Instant;
import java.util.List;

/**
 * 1-hop entity lookup returned by {@code GET /v1/entities/{type}/{identifier}} (spec §10).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record EntityNeighborhoodResponse(
        EntityNodeItem entity,
        String containingClusterId,
        List<NeighborEdgeItem> edges,
        List<EntityNodeItem> neighbors
) {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record EntityNodeItem(
            String id,
            EntityType type,
            String value,
            int degree,
            boolean supernode,
            String clusterId,
            Instant firstSeen,
            Instant lastSeen
    ) {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record NeighborEdgeItem(
            String accountId,
            String identifierId,
            EntityType identifierType,
            double weight,
            long count,
            EdgeStrength strength,
            Instant firstSeen,
            Instant lastSeen
    ) {
    }
}


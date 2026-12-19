package com.ringwatch.scoring.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EntityType;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record EntityRiskResponse(
        String entityId,
        EntityType entityType,
        double risk,
        String source,
        int hopDepth,
        Instant updatedAt
) {
}


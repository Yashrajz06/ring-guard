package com.ringwatch.scoring.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PatternWeightResponse(
        String reasonCode,
        String metricKey,
        double baseWeight,
        double multiplier,
        double effectiveWeight,
        long dismissalCount,
        Instant updatedAt
) {
}


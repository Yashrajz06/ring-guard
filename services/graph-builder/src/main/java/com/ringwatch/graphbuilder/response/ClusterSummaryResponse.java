package com.ringwatch.graphbuilder.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ClusterSummaryResponse(
        String clusterId,
        int size,
        int accountCount,
        int strongEdgeCount,
        int supportingEdgeCount,
        double avgStrongEdgeWeight,
        Instant createdAt,
        Instant updatedAt
) {
}


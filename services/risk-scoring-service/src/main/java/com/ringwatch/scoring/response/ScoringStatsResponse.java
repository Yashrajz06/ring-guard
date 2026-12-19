package com.ringwatch.scoring.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ScoringStatsResponse(
        long totalScoreComputations,
        long totalAlertsRaised,
        long totalDecisionsProcessed,
        long trackedRiskEntities,
        long pendingAlertOutboxCount,
        long publishedAlertsCount,
        Instant sampledAt
) {
}


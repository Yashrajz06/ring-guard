package com.ringwatch.scoring.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Explainable cluster score returned by {@code GET /v1/clusters/{id}/explanation} (spec §8.4, §8.6, §10).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ClusterExplanationResponse(
        String clusterId,
        long graphVersion,
        double score,
        double threshold,
        boolean alertRaised,
        int accountCount,
        Map<String, Double> features,
        List<RankedReasonItem> rankedReasons,
        List<ScoreHistoryPoint> scoreHistory,
        String triggeringEventId,
        Instant triggeringEventReceivedAt,
        Instant computedAt
) {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record RankedReasonItem(
            String code,
            String metricKey,
            String description,
            double featureValue,
            double baseWeight,
            double multiplier,
            double effectiveWeight,
            double contribution
    ) {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ScoreHistoryPoint(
            long scoreId,
            long graphVersion,
            double score,
            boolean alertRaised,
            int accountCount,
            Instant computedAt
    ) {
    }
}


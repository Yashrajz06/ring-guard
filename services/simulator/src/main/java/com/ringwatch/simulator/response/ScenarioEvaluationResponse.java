package com.ringwatch.simulator.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.simulator.domain.FraudPattern;

import java.time.Instant;
import java.util.List;

/**
 * Quantitative evaluation report comparing detected clusters/alerts against ground truth
 * (spec §10, §18: ring recall, ring precision, false-positive rate on hard negatives, latency).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ScenarioEvaluationResponse(
        String scenarioId,
        long seed,
        double overlapThreshold,
        int totalInjectedRings,
        int detectedRings,
        double ringRecall,
        int totalDetectionsEvaluated,
        int truePositiveDetections,
        double ringPrecision,
        int totalHardNegativeGroups,
        int falsePositiveHardNegativeGroups,
        double hardNegativeFalsePositiveRate,
        Long detectionLatencyP50Ms,
        Long detectionLatencyP95Ms,
        List<RingMatchSummary> ringMatches,
        Instant evaluatedAt
) {
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record RingMatchSummary(
            String ringId,
            FraudPattern pattern,
            int ringAccountCount,
            boolean detected,
            String matchedClusterId,
            double memberRecallOverlap,
            Long detectionLatencyMs
    ) {
    }
}


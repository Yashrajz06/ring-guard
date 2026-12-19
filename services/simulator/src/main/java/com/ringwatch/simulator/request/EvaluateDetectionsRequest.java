package com.ringwatch.simulator.request;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Optional request body for {@code POST /v1/sim/scenarios/{id}/evaluation} allowing benchmarks
 * or tests to evaluate arbitrary detected clusters/alerts against ground truth directly.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record EvaluateDetectionsRequest(
        @DecimalMin("0.05") @DecimalMax("1.0") Double overlapThreshold,
        @Valid List<DetectedAlertCandidate> detections
) {
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record DetectedAlertCandidate(
            @NotBlank String clusterId,
            @NotEmpty Set<String> accountIds,
            double score,
            Instant alertedAt
    ) {
    }
}


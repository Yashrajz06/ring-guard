package com.ringwatch.cases.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

/**
 * Operational metrics returned by {@code GET /v1/ops/stats} (spec §10, §15, §17).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record OpsStatsResponse(
        long totalAlerts,
        long openAlerts,
        long inReviewAlerts,
        long confirmedFraudAlerts,
        long dismissedAlerts,
        long openCases,
        long closedCases,
        long totalDecisions,
        long auditLogEntries,
        long pendingDecisionOutbox,
        long publishedDecisions,
        double avgEventToAlertLatencyMs,
        long p95EventToAlertLatencyMs,
        Instant sampledAt
) {
}


package com.ringwatch.cases.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.cases.domain.AlertPriority;
import com.ringwatch.cases.domain.AlertStatus;
import com.ringwatch.contracts.event.AlertRaised;

import java.time.Instant;
import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AlertResponse(
        String id,
        String caseId,
        String clusterId,
        double score,
        double threshold,
        int accountCount,
        AlertPriority priority,
        AlertStatus status,
        List<AlertRaised.Reason> topReasons,
        String triggeringEventId,
        Instant triggeringEventReceivedAt,
        Long eventToAlertLatencyMs,
        Instant createdAt,
        Instant updatedAt
) {
}


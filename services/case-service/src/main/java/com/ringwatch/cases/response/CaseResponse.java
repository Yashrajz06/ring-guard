package com.ringwatch.cases.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.cases.domain.CaseStatus;

import java.time.Instant;
import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CaseResponse(
        String id,
        String alertId,
        String clusterId,
        String assignee,
        CaseStatus status,
        AlertResponse alert,
        List<CaseDecisionResponse> decisions,
        Instant openedAt,
        Instant updatedAt,
        Instant closedAt
) {
}


package com.ringwatch.cases.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.Decision;

import java.time.Instant;
import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CaseDecisionResponse(
        String id,
        String caseId,
        String alertId,
        String clusterId,
        String analystId,
        String analystEmail,
        Decision decision,
        String note,
        List<String> entityIds,
        List<String> reasonCodes,
        Instant decidedAt
) {
}


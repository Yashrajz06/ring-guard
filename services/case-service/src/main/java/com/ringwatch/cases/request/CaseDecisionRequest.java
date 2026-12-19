package com.ringwatch.cases.request;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.Decision;
import jakarta.validation.constraints.NotNull;

import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CaseDecisionRequest(
        @NotNull Decision decision,
        String note,
        List<String> entityIds,
        List<String> reasonCodes
) {
}


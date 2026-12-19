package com.ringwatch.cases.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.AnalystRole;

import java.time.Instant;
import java.util.Map;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AuditLogResponse(
        long id,
        String actor,
        AnalystRole actorRole,
        String action,
        String target,
        Map<String, Object> details,
        Instant at
) {
}


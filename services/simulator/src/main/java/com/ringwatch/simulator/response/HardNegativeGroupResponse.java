package com.ringwatch.simulator.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.simulator.domain.HardNegativeType;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record HardNegativeGroupResponse(
        String groupId,
        HardNegativeType negativeType,
        int accountCount,
        List<String> accountIds,
        Map<String, List<String>> sharedIdentifiers,
        Instant createdAt
) {
}


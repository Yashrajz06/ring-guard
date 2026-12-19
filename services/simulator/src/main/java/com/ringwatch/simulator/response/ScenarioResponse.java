package com.ringwatch.simulator.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.simulator.domain.DeliveryMode;
import com.ringwatch.simulator.domain.ScenarioStatus;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ScenarioResponse(
        String id,
        long seed,
        ScenarioStatus status,
        DeliveryMode deliveryMode,
        int eventsPerSecond,
        int totalPlannedEvents,
        int eventsEmitted,
        int eventsFailed,
        int injectedRingCount,
        int hardNegativeGroupCount,
        String errorMessage,
        Instant startedAt,
        Instant finishedAt
) {
}


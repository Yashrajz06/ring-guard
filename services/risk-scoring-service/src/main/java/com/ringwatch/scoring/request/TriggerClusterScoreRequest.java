package com.ringwatch.scoring.request;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TriggerClusterScoreRequest(
        String triggeringEventId,
        Instant triggeringEventReceivedAt,
        Boolean forceAlert
) {
}


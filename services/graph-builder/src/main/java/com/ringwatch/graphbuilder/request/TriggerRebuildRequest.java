package com.ringwatch.graphbuilder.request;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

/**
 * Optional request body for manually triggering an active-edge connected-components rebuild.
 * When {@code referenceTime} is null, the service's UTC clock instant is used.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TriggerRebuildRequest(
        Instant referenceTime
) {
}


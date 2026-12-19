package com.ringwatch.ingestion.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record IngestionStatsResponse(
        long totalPersistedEvents,
        long pendingOutboxMessages,
        long publishedOutboxMessages,
        long failedOutboxMessages,
        Instant sampledAt
) {
}


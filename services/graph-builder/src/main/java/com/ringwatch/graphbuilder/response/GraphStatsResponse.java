package com.ringwatch.graphbuilder.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record GraphStatsResponse(
        int nodeCount,
        int accountCount,
        int edgeCount,
        int clusterCount,
        int supernodeCount,
        long graphVersion,
        long eventsProcessed,
        long duplicateEvents,
        long lateEvents,
        long clusterChangesEmitted,
        long pendingOutboxCount,
        long publishedClusterChanges,
        Instant sampledAt
) {
}

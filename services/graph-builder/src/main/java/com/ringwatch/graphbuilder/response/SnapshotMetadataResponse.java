package com.ringwatch.graphbuilder.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record SnapshotMetadataResponse(
        long id,
        String s3Key,
        long kafkaOffset,
        long graphVersion,
        int nodeCount,
        int edgeCount,
        int clusterCount,
        long durationMs,
        Instant createdAt
) {
}


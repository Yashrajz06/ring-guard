package com.ringwatch.gateway.model;

import com.ringwatch.gateway.domain.DownstreamService;

import java.time.Instant;

public record RouteAuditRecord(
        String correlationId,
        String method,
        String path,
        DownstreamService targetService,
        int statusCode,
        long durationMs,
        Instant timestamp
) {
}


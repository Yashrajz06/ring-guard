package com.ringwatch.gateway.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.gateway.model.RouteAuditRecord;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record GatewayStatsResponse(
        long totalForwardedRequests,
        long rateLimitedRequests,
        long unauthorizedRequests,
        Map<String, String> serviceRoutes,
        List<RouteAuditRecord> recentRoutes,
        Instant sampledAt
) {
}


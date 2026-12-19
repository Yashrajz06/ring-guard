package com.ringwatch.gateway.utils;

import com.ringwatch.contracts.domain.AnalystRole;
import com.ringwatch.gateway.domain.DownstreamService;

import java.util.Optional;

/**
 * Maps inbound {@code /v1/**} paths to their owning downstream microservice and minimum RBAC role.
 */
public final class RouteMatcherUtils {

    public static Optional<DownstreamService> resolveTargetService(String path) {
        if (path == null || !path.startsWith("/v1/")) {
            return Optional.empty();
        }
        if (path.startsWith("/v1/events") || path.startsWith("/v1/ingestion")) {
            return Optional.of(DownstreamService.INGESTION);
        }
        if (path.startsWith("/v1/scoring")
                || (path.startsWith("/v1/clusters/") && (
                path.endsWith("/explanation")
                        || path.endsWith("/scores")
                        || path.endsWith("/score")))
                || (path.startsWith("/v1/entities/") && path.endsWith("/risk"))) {
            return Optional.of(DownstreamService.RISK_SCORING);
        }
        if (path.startsWith("/v1/clusters")
                || path.startsWith("/v1/entities")
                || path.startsWith("/v1/graph")) {
            return Optional.of(DownstreamService.GRAPH_BUILDER);
        }
        if (path.startsWith("/v1/auth")
                || path.startsWith("/v1/alerts")
                || path.startsWith("/v1/cases")
                || path.startsWith("/v1/audit")
                || path.startsWith("/v1/ops")) {
            return Optional.of(DownstreamService.CASE_SERVICE);
        }
        if (path.startsWith("/v1/sim")) {
            return Optional.of(DownstreamService.SIMULATOR);
        }
        return Optional.empty();
    }

    public static boolean isPublicRoute(String method, String path) {
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        if (path.startsWith("/actuator")
                || "/v1/auth/login".equals(path)
                || "/v1/auth/refresh".equals(path)) {
            return true;
        }
        // High-throughput machine-to-machine ingestion route (POST /v1/events)
        return "POST".equalsIgnoreCase(method) && path.startsWith("/v1/events");
    }

    public static AnalystRole requiredRoleFor(String method, String path) {
        if (path.startsWith("/v1/ops") || path.startsWith("/v1/audit")) {
            return AnalystRole.LEAD;
        }
        if (path.startsWith("/v1/sim") && "POST".equalsIgnoreCase(method)) {
            return AnalystRole.ADMIN;
        }
        if (path.startsWith("/v1/graph/rebuild") || path.startsWith("/v1/graph/hydrate")) {
            return AnalystRole.ADMIN;
        }
        return AnalystRole.ANALYST;
    }

    private RouteMatcherUtils() {
    }
}


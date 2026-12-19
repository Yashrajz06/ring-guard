package com.ringwatch.gateway.config;

import com.ringwatch.gateway.domain.DownstreamService;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ringwatch.gateway")
public record GatewayProperties(
        String jwtSecret,
        String ingestionUrl,
        String graphBuilderUrl,
        String riskScoringUrl,
        String caseServiceUrl,
        String simulatorUrl,
        int rateLimitCapacity,
        double rateLimitRefillPerSecond,
        String allowedOrigins
) {
    public GatewayProperties {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalArgumentException("ringwatch.gateway.jwt-secret must be configured");
        }
        if (ingestionUrl == null || ingestionUrl.isBlank()) ingestionUrl = "http://localhost:8081";
        if (graphBuilderUrl == null || graphBuilderUrl.isBlank()) graphBuilderUrl = "http://localhost:8082";
        if (riskScoringUrl == null || riskScoringUrl.isBlank()) riskScoringUrl = "http://localhost:8083";
        if (caseServiceUrl == null || caseServiceUrl.isBlank()) caseServiceUrl = "http://localhost:8084";
        if (simulatorUrl == null || simulatorUrl.isBlank()) simulatorUrl = "http://localhost:8085";
        if (rateLimitCapacity < 1) rateLimitCapacity = 500;
        if (rateLimitRefillPerSecond <= 0.0) rateLimitRefillPerSecond = 250.0;
        if (allowedOrigins == null || allowedOrigins.isBlank()) {
            allowedOrigins = "http://localhost:3000,http://127.0.0.1:3000";
        }
    }

    public String baseUrlFor(DownstreamService service) {
        return switch (service) {
            case INGESTION -> ingestionUrl;
            case GRAPH_BUILDER -> graphBuilderUrl;
            case RISK_SCORING -> riskScoringUrl;
            case CASE_SERVICE -> caseServiceUrl;
            case SIMULATOR -> simulatorUrl;
        };
    }
}


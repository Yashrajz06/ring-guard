package com.ringwatch.cases.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ringwatch.cases")
public record CaseServiceProperties(
        String jwtSecret,
        long accessTokenTtlSeconds,
        long refreshTokenTtlSeconds,
        Boolean consumerEnabled,
        Boolean outboxRelayEnabled,
        long outboxPollIntervalMs,
        int outboxBatchSize,
        Boolean seedDemoAnalysts
) {
    public CaseServiceProperties {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalArgumentException("ringwatch.cases.jwt-secret must be configured");
        }
        if (accessTokenTtlSeconds < 60L) accessTokenTtlSeconds = 900L;
        if (refreshTokenTtlSeconds < 300L) refreshTokenTtlSeconds = 604_800L;
        if (consumerEnabled == null) consumerEnabled = true;
        if (outboxRelayEnabled == null) outboxRelayEnabled = true;
        if (outboxPollIntervalMs < 50L) outboxPollIntervalMs = 200L;
        if (outboxBatchSize < 1) outboxBatchSize = 100;
        if (seedDemoAnalysts == null) seedDemoAnalysts = true;
    }
}


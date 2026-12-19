package com.ringwatch.graphbuilder.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ringwatch.graph")
public record GraphBuilderProperties(
        String hashSecret,
        int minAccountPopulation,
        int supernodeDegreeCap,
        double mergeThreshold,
        int edgeExpiryDays,
        int allowedLatenessMinutes,
        int minAccountsForCluster,
        int dedupeWindowSize,
        int defaultMaxGraphNodes,
        int hardMaxGraphNodes,
        boolean consumerEnabled,
        Boolean scheduledRebuildEnabled,
        long rebuildIntervalMs,
        Boolean outboxRelayEnabled,
        long outboxPollIntervalMs,
        int outboxBatchSize,
        Boolean hydrateOnStartup
) {
    public GraphBuilderProperties {
        if (hashSecret == null || hashSecret.isBlank()) {
            throw new IllegalArgumentException("ringwatch.graph.hash-secret must be configured");
        }
        if (minAccountPopulation < 2) minAccountPopulation = 1_000;
        if (supernodeDegreeCap < 1) supernodeDegreeCap = 50;
        if (mergeThreshold < 0.0) mergeThreshold = 1.50;
        if (edgeExpiryDays < 1) edgeExpiryDays = 30;
        if (allowedLatenessMinutes < 0) allowedLatenessMinutes = 15;
        if (minAccountsForCluster < 1) minAccountsForCluster = 2;
        if (dedupeWindowSize < 1) dedupeWindowSize = 100_000;
        if (defaultMaxGraphNodes < 10) defaultMaxGraphNodes = 120;
        if (hardMaxGraphNodes < defaultMaxGraphNodes) hardMaxGraphNodes = 500;
        if (scheduledRebuildEnabled == null) scheduledRebuildEnabled = true;
        if (rebuildIntervalMs < 1_000L) rebuildIntervalMs = 300_000L;
        if (outboxRelayEnabled == null) outboxRelayEnabled = true;
        if (outboxPollIntervalMs < 50L) outboxPollIntervalMs = 200L;
        if (outboxBatchSize < 1) outboxBatchSize = 100;
        if (hydrateOnStartup == null) hydrateOnStartup = true;
    }
}

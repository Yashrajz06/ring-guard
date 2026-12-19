package com.ringwatch.ingestion.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ringwatch.ingestion")
public record IngestionProperties(
        String hashSecret,
        int maxPayloadBytes,
        int rateLimitPerSecond,
        int rateLimitBurst,
        OutboxProperties outbox,
        ArchiveProperties archive
) {

    public record OutboxProperties(
            boolean schedulingEnabled,
            long pollDelayMs,
            int batchSize,
            int maxAttempts,
            long sendTimeoutMs
    ) {
        public OutboxProperties {
            if (pollDelayMs <= 0) pollDelayMs = 200L;
            if (batchSize <= 0) batchSize = 100;
            if (maxAttempts <= 0) maxAttempts = 20;
            if (sendTimeoutMs <= 0) sendTimeoutMs = 5_000L;
        }
    }

    public record ArchiveProperties(
            boolean enabled,
            String directory
    ) {
        public ArchiveProperties {
            if (directory == null || directory.isBlank()) {
                directory = "/tmp/ringwatch-archive";
            }
        }
    }

    public IngestionProperties {
        if (hashSecret == null || hashSecret.isBlank()) {
            throw new IllegalArgumentException("ringwatch.ingestion.hash-secret must be configured");
        }
        if (maxPayloadBytes <= 0) maxPayloadBytes = 65_536;
        if (rateLimitPerSecond <= 0) rateLimitPerSecond = 2_000;
        if (rateLimitBurst <= 0) rateLimitBurst = Math.max(rateLimitPerSecond, 4_000);
        if (outbox == null) outbox = new OutboxProperties(true, 200L, 100, 20, 5_000L);
        if (archive == null) archive = new ArchiveProperties(false, "/tmp/ringwatch-archive");
    }
}


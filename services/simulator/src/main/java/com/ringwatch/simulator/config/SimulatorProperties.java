package com.ringwatch.simulator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "ringwatch.simulator")
public record SimulatorProperties(
        String ingestionBaseUrl,
        String caseServiceBaseUrl,
        String authToken,
        int defaultEventsPerSecond,
        double ringDetectionOverlapThreshold,
        Duration httpConnectTimeout,
        Duration httpReadTimeout
) {
    public SimulatorProperties {
        if (ingestionBaseUrl == null || ingestionBaseUrl.isBlank()) {
            ingestionBaseUrl = "http://localhost:8081";
        }
        if (caseServiceBaseUrl == null || caseServiceBaseUrl.isBlank()) {
            caseServiceBaseUrl = "http://localhost:8084";
        }
        if (defaultEventsPerSecond < 0) {
            defaultEventsPerSecond = 50;
        }
        if (ringDetectionOverlapThreshold <= 0.0 || ringDetectionOverlapThreshold > 1.0) {
            ringDetectionOverlapThreshold = 0.50;
        }
        if (httpConnectTimeout == null) {
            httpConnectTimeout = Duration.ofSeconds(3);
        }
        if (httpReadTimeout == null) {
            httpReadTimeout = Duration.ofSeconds(5);
        }
    }
}


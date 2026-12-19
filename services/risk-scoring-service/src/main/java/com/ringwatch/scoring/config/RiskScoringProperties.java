package com.ringwatch.scoring.config;

import com.ringwatch.scoring.domain.FeatureCode;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ringwatch.scoring")
public record RiskScoringProperties(
        String hashSecret,
        String graphBuilderBaseUrl,
        double alertThreshold,
        double alertCooldownDelta,
        double squashingSteepness,
        int burstWindowMinutes,
        int propagationMaxDepth,
        double propagationDecay,
        double weightNormalizationCap,
        double dismissalDecayFactor,
        double minPatternMultiplier,
        Boolean consumerEnabled,
        Boolean outboxRelayEnabled,
        long outboxPollIntervalMs,
        int outboxBatchSize,
        Weights weights
) {
    public record Weights(
            double accountCount,
            double accountsPerDevice,
            double creationBurst,
            double sharedCardRatio,
            double chargebackRate,
            double velocity,
            double confirmedFraudNeighbors,
            double avgEdgeWeight
    ) {
        public Weights {
            if (accountCount <= 0.0) accountCount = 0.25;
            if (accountsPerDevice <= 0.0) accountsPerDevice = 0.45;
            if (creationBurst <= 0.0) creationBurst = 0.35;
            if (sharedCardRatio <= 0.0) sharedCardRatio = 0.40;
            if (chargebackRate <= 0.0) chargebackRate = 0.45;
            if (velocity <= 0.0) velocity = 0.20;
            if (confirmedFraudNeighbors <= 0.0) confirmedFraudNeighbors = 0.60;
            if (avgEdgeWeight <= 0.0) avgEdgeWeight = 0.25;
        }

        public static Weights defaults() {
            return new Weights(0.25, 0.45, 0.35, 0.40, 0.45, 0.20, 0.60, 0.25);
        }

        public double forFeature(FeatureCode code) {
            return switch (code) {
                case ACCOUNT_COUNT -> accountCount;
                case SHARED_DEVICES -> accountsPerDevice;
                case CREATION_BURST -> creationBurst;
                case SHARED_CARDS -> sharedCardRatio;
                case CHARGEBACK_RATE -> chargebackRate;
                case HIGH_VELOCITY -> velocity;
                case CONFIRMED_FRAUD_NEIGHBORS -> confirmedFraudNeighbors;
                case STRONG_EVIDENCE_WEIGHT -> avgEdgeWeight;
            };
        }
    }

    public RiskScoringProperties {
        if (hashSecret == null || hashSecret.isBlank()) {
            throw new IllegalArgumentException("ringwatch.scoring.hash-secret must be configured");
        }
        if (graphBuilderBaseUrl == null || graphBuilderBaseUrl.isBlank()) {
            graphBuilderBaseUrl = "http://localhost:8082";
        }
        if (alertThreshold <= 0.0 || alertThreshold >= 1.0) alertThreshold = 0.65;
        if (alertCooldownDelta < 0.0) alertCooldownDelta = 0.05;
        if (squashingSteepness <= 0.0) squashingSteepness = 1.35;
        if (burstWindowMinutes < 1) burstWindowMinutes = 60;
        if (propagationMaxDepth < 1) propagationMaxDepth = 3;
        if (propagationDecay <= 0.0 || propagationDecay > 1.0) propagationDecay = 0.50;
        if (weightNormalizationCap <= 0.0) weightNormalizationCap = 6.25;
        if (dismissalDecayFactor <= 0.0 || dismissalDecayFactor >= 1.0) dismissalDecayFactor = 0.90;
        if (minPatternMultiplier <= 0.0 || minPatternMultiplier > 1.0) minPatternMultiplier = 0.50;
        if (consumerEnabled == null) consumerEnabled = true;
        if (outboxRelayEnabled == null) outboxRelayEnabled = true;
        if (outboxPollIntervalMs < 50L) outboxPollIntervalMs = 200L;
        if (outboxBatchSize < 1) outboxBatchSize = 100;
        if (weights == null) weights = Weights.defaults();
    }
}


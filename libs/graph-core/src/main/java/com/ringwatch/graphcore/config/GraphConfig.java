package com.ringwatch.graphcore.config;

import com.ringwatch.contracts.domain.EntityType;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Tunable parameters for the entity graph, IDF-style edge weighting, supernode controls,
 * and incremental clustering (spec §8.2, §8.3, §8.7).
 *
 * @param baseWeights            prior strength {@code base(type)} per identifier type
 * @param minAccountPopulation   floor on {@code N_accounts} during cold start so early rare edges stay positive
 * @param supernodeDegreeCap     maximum identifier degree before it is marked a supernode (e.g. 50)
 * @param mergeThreshold         minimum weight for a non-supernode edge to be {@code STRONG} and merge clusters
 * @param edgeExpiryWindow       event-time age after which inactive edges expire during rebuild (default 30d)
 * @param allowedLatenessWindow  event-time lateness threshold before an event is flagged as late
 * @param minAccountsForCluster  minimum distinct accounts in a component before it is tracked as a cluster
 * @param dedupeWindowSize       bounded set size of recent {@code eventId}s for replay idempotency
 */
public record GraphConfig(
        Map<EntityType, Double> baseWeights,
        int minAccountPopulation,
        int supernodeDegreeCap,
        double mergeThreshold,
        Duration edgeExpiryWindow,
        Duration allowedLatenessWindow,
        int minAccountsForCluster,
        int dedupeWindowSize
) {

    public GraphConfig {
        Objects.requireNonNull(baseWeights, "baseWeights");
        Objects.requireNonNull(edgeExpiryWindow, "edgeExpiryWindow");
        Objects.requireNonNull(allowedLatenessWindow, "allowedLatenessWindow");
        if (minAccountPopulation < 2) {
            throw new IllegalArgumentException("minAccountPopulation must be >= 2");
        }
        if (supernodeDegreeCap < 1) {
            throw new IllegalArgumentException("supernodeDegreeCap must be >= 1");
        }
        if (mergeThreshold < 0.0 || Double.isNaN(mergeThreshold)) {
            throw new IllegalArgumentException("mergeThreshold must be >= 0.0");
        }
        if (edgeExpiryWindow.isZero() || edgeExpiryWindow.isNegative()) {
            throw new IllegalArgumentException("edgeExpiryWindow must be positive");
        }
        if (allowedLatenessWindow.isNegative()) {
            throw new IllegalArgumentException("allowedLatenessWindow must be >= 0");
        }
        if (minAccountsForCluster < 1) {
            throw new IllegalArgumentException("minAccountsForCluster must be >= 1");
        }
        if (dedupeWindowSize < 1) {
            throw new IllegalArgumentException("dedupeWindowSize must be >= 1");
        }

        EnumMap<EntityType, Double> copy = new EnumMap<>(EntityType.class);
        for (EntityType type : EntityType.values()) {
            if (type.isIdentifier()) {
                double w = baseWeights.getOrDefault(type, 0.0);
                if (w < 0.0 || Double.isNaN(w)) {
                    throw new IllegalArgumentException("Base weight for " + type + " must be >= 0.0");
                }
                copy.put(type, w);
            }
        }
        baseWeights = Map.copyOf(copy);
    }

    /**
     * Production defaults (spec §8.2, §8.3):
     * <ul>
     *   <li>{@code DEVICE} and {@code CARD} have high base weights (1.00).</li>
     *   <li>{@code PHONE} (0.85), {@code EMAIL} (0.75), {@code ADDRESS} (0.50) are moderate-to-high.</li>
     *   <li>{@code IP} is low (0.10) so shared NAT / campus Wi-Fi never merges clusters on IP alone.</li>
     *   <li>Supernode cap = 50, merge threshold = 1.50, 30-day edge expiry, 15-minute lateness window.</li>
     * </ul>
     */
    public static GraphConfig defaults() {
        return new GraphConfig(
                defaultBaseWeights(),
                1_000,
                50,
                1.50,
                Duration.ofDays(30),
                Duration.ofMinutes(15),
                2,
                100_000
        );
    }

    /**
     * Naive unweighted baseline for Ablation 1 (spec §18):
     * every shared identifier merges clusters with no supernode cap and zero threshold.
     */
    public static GraphConfig naive() {
        Map<EntityType, Double> uniform = Map.of(
                EntityType.DEVICE, 1.0,
                EntityType.CARD, 1.0,
                EntityType.PHONE, 1.0,
                EntityType.EMAIL, 1.0,
                EntityType.ADDRESS, 1.0,
                EntityType.IP, 1.0
        );
        return new GraphConfig(
                uniform,
                1_000,
                Integer.MAX_VALUE,
                0.0,
                Duration.ofDays(30),
                Duration.ofMinutes(15),
                2,
                100_000
        );
    }

    public static Map<EntityType, Double> defaultBaseWeights() {
        return Map.of(
                EntityType.DEVICE, 1.00,
                EntityType.CARD, 1.00,
                EntityType.PHONE, 0.85,
                EntityType.EMAIL, 0.75,
                EntityType.ADDRESS, 0.50,
                EntityType.IP, 0.10
        );
    }

    public double baseWeight(EntityType identifierType) {
        if (!identifierType.isIdentifier()) {
            throw new IllegalArgumentException("Expected identifier type, got " + identifierType);
        }
        return baseWeights.getOrDefault(identifierType, 0.0);
    }
}


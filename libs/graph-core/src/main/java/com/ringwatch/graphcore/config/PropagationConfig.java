package com.ringwatch.graphcore.config;

/**
 * Configuration for analyst-feedback risk propagation (spec §8.5).
 *
 * @param maxDepth               maximum graph hops from confirmed seed entities (spec default: 3)
 * @param decay                  per-hop attenuation factor in (0, 1] (spec default: 0.5)
 * @param weightNormalizationCap edge weight mapped to normalized strength 1.0 (clamped to [0, 1])
 */
public record PropagationConfig(
        int maxDepth,
        double decay,
        double weightNormalizationCap
) {

    public PropagationConfig {
        if (maxDepth < 1) {
            throw new IllegalArgumentException("maxDepth must be >= 1");
        }
        if (decay <= 0.0 || decay > 1.0 || Double.isNaN(decay)) {
            throw new IllegalArgumentException("decay must be in (0.0, 1.0]");
        }
        if (weightNormalizationCap <= 0.0 || Double.isNaN(weightNormalizationCap)) {
            throw new IllegalArgumentException("weightNormalizationCap must be > 0.0");
        }
    }

    public static PropagationConfig defaults() {
        return new PropagationConfig(3, 0.5, 6.25);
    }

    /** Normalizes a non-negative IDF edge weight into {@code [0.0, 1.0]}. */
    public double normalizeWeight(double edgeWeight) {
        if (edgeWeight <= 0.0 || Double.isNaN(edgeWeight)) {
            return 0.0;
        }
        return Math.min(1.0, edgeWeight / weightNormalizationCap);
    }
}


package com.ringwatch.graphcore.domain;

/**
 * Classification of an edge under the strong-edge merge rule (spec §8.2).
 */
public enum EdgeStrength {
    /** Non-supernode identifier with {@code weight >= mergeThreshold}; merges clusters in union-find. */
    STRONG,
    /** Below {@code mergeThreshold} or attached to a supernode; visible as supporting context only. */
    SUPPORTING;

    public boolean mergesClusters() {
        return this == STRONG;
    }
}


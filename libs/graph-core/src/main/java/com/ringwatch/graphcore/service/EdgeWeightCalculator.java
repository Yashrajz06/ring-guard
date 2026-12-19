package com.ringwatch.graphcore.service;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.domain.EdgeStrength;

/**
 * Computes IDF-style edge weights and applies supernode + strong-edge merge rules (spec §8.2).
 */
public interface EdgeWeightCalculator {

    /** Returns {@code true} if an identifier's degree exceeds the configured supernode cap. */
    boolean isSupernode(EntityType identifierType, int identifierDegree);

    /**
     * Computes {@code base(type) * ln(max(activeAccountCount, minPopulation) / (1 + identifierDegree))},
     * clamped to {@code >= 0.0}.
     */
    double computeWeight(EntityType identifierType, int identifierDegree, int activeAccountCount);

    /**
     * Applies the strong-edge rule: {@link EdgeStrength#STRONG} iff the identifier is not a supernode
     * and {@code weight >= mergeThreshold}.
     */
    EdgeStrength classify(EntityType identifierType, int identifierDegree, double weight);
}


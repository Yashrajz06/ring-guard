package com.ringwatch.graphcore.service;

import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.response.PropagationResult;

import java.util.Map;
import java.util.Set;

/**
 * Propagates analyst-confirmed fraud risk to neighboring entities with bounded depth and decay,
 * never crossing supernodes (spec §8.5).
 */
public interface RiskPropagator {

    /**
     * Seeds non-supernode {@code confirmedSeeds} at risk {@code 1.0}, propagates up to
     * {@code maxDepth} hops over active edges in {@code graph}, and merges with {@code existingRisks}.
     */
    PropagationResult propagate(
            FraudGraphEngine graph,
            Set<EntityId> confirmedSeeds,
            Map<EntityId, Double> existingRisks
    );
}


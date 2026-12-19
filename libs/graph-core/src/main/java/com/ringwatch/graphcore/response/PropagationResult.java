package com.ringwatch.graphcore.response;

import com.ringwatch.graphcore.model.EntityId;

import java.util.Map;

/**
 * Outcome of analyst-feedback risk propagation (spec §8.5).
 *
 * @param updatedRisks   complete merged map of non-zero entity risks in {@code (0.0, 1.0]}
 * @param increasedRisks subset of entities whose risk strictly increased in this propagation pass
 */
public record PropagationResult(
        Map<EntityId, Double> updatedRisks,
        Map<EntityId, Double> increasedRisks
) {
    public PropagationResult {
        updatedRisks = updatedRisks == null ? Map.of() : Map.copyOf(updatedRisks);
        increasedRisks = increasedRisks == null ? Map.of() : Map.copyOf(increasedRisks);
    }
}


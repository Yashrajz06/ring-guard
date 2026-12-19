package com.ringwatch.graphcore.service.impl;

import com.ringwatch.graphcore.config.PropagationConfig;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.model.GraphEdge;
import com.ringwatch.graphcore.model.GraphNode;
import com.ringwatch.graphcore.response.PropagationResult;
import com.ringwatch.graphcore.service.FraudGraphEngine;
import com.ringwatch.graphcore.service.RiskPropagator;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Exact layered-relaxation implementation of spec §8.5:
 * <pre>
 *   risk(neighbor) = max(risk(neighbor), decay * edge_weight_norm * risk(source))
 *   depth &lt;= maxDepth, never crossing supernodes
 * </pre>
 * Layered relaxation starting solely from {@code confirmedSeeds} guarantees:
 * <ul>
 *   <li>Order independence (result does not depend on map or adjacency iteration order).</li>
 *   <li>Strict hop bound {@code <= maxDepth}.</li>
 *   <li>Idempotency if the same decision event is replayed against already-updated {@code existingRisks}.</li>
 * </ul>
 */
public final class BoundedRiskPropagator implements RiskPropagator {

    private static final double EPSILON = 1e-12;

    private final PropagationConfig config;

    public BoundedRiskPropagator(PropagationConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    @Override
    public PropagationResult propagate(
            FraudGraphEngine graph,
            Set<EntityId> confirmedSeeds,
            Map<EntityId, Double> existingRisks
    ) {
        Objects.requireNonNull(graph, "graph");
        Objects.requireNonNull(confirmedSeeds, "confirmedSeeds");
        Objects.requireNonNull(existingRisks, "existingRisks");

        Map<EntityId, Double> currentWave = new LinkedHashMap<>();
        for (EntityId seed : confirmedSeeds) {
            Optional<GraphNode> node = graph.findNode(seed);
            if (node.isPresent() && !node.get().supernode()) {
                currentWave.put(seed, 1.0);
            }
        }

        for (int depth = 1; depth <= config.maxDepth(); depth++) {
            Map<EntityId, Double> nextWave = new LinkedHashMap<>(currentWave);
            for (Map.Entry<EntityId, Double> entry : currentWave.entrySet()) {
                EntityId source = entry.getKey();
                double sourceRisk = entry.getValue();
                if (sourceRisk <= 0.0 || isSupernode(graph, source)) {
                    continue;
                }
                for (GraphEdge edge : graph.edgesOf(source)) {
                    EntityId neighbor = edge.key().otherEndpoint(source);
                    if (isSupernode(graph, neighbor)) {
                        continue;
                    }
                    double edgeNorm = config.normalizeWeight(edge.weight());
                    double candidate = config.decay() * edgeNorm * sourceRisk;
                    if (candidate > nextWave.getOrDefault(neighbor, 0.0)) {
                        nextWave.put(neighbor, candidate);
                    }
                }
            }
            currentWave = nextWave;
        }

        Map<EntityId, Double> merged = new LinkedHashMap<>(existingRisks);
        Map<EntityId, Double> increased = new LinkedHashMap<>();

        for (Map.Entry<EntityId, Double> entry : currentWave.entrySet()) {
            EntityId entity = entry.getKey();
            double propagated = Math.min(1.0, entry.getValue());
            double previous = existingRisks.getOrDefault(entity, 0.0);
            if (propagated > previous + EPSILON) {
                merged.put(entity, propagated);
                increased.put(entity, propagated);
            }
        }

        return new PropagationResult(merged, increased);
    }

    private static boolean isSupernode(FraudGraphEngine graph, EntityId id) {
        return graph.findNode(id).map(GraphNode::supernode).orElse(false);
    }
}


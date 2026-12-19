package com.ringwatch.graphcore.service;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.model.HashedIdentifier;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.config.PropagationConfig;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.response.PropagationResult;
import com.ringwatch.graphcore.service.impl.BoundedRiskPropagator;
import com.ringwatch.graphcore.service.impl.InMemoryFraudGraphEngine;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BoundedRiskPropagatorTest {

    private static final Instant T0 = Instant.parse("2026-11-06T10:00:00Z");

    @Test
    void propagatesWithDecayUpToMaxDepthAndStopsBeyond() {
        // Chain: acc_1 --(hop1)--> dev_1 --(hop2)--> acc_2 --(hop3)--> card_2 --(hop4)--> acc_3
        var graph = new InMemoryFraudGraphEngine();
        graph.applyEvent(evt("e1", "acc_1", EntityType.DEVICE, "dev_1"));
        graph.applyEvent(evt("e2", "acc_2", EntityType.DEVICE, "dev_1"));
        graph.applyEvent(evt("e3", "acc_2", EntityType.CARD, "card_2"));
        graph.applyEvent(evt("e4", "acc_3", EntityType.CARD, "card_2"));

        var propagator = new BoundedRiskPropagator(PropagationConfig.defaults()); // maxDepth = 3, decay = 0.5
        EntityId seed = EntityId.account("acc_1");

        PropagationResult res = propagator.propagate(graph, Set.of(seed), Map.of());

        double rSeed = res.updatedRisks().getOrDefault(seed, 0.0);
        double rHop1 = res.updatedRisks().getOrDefault(EntityId.of(EntityType.DEVICE, "dev_1"), 0.0);
        double rHop2 = res.updatedRisks().getOrDefault(EntityId.account("acc_2"), 0.0);
        double rHop3 = res.updatedRisks().getOrDefault(EntityId.of(EntityType.CARD, "card_2"), 0.0);
        double rHop4 = res.updatedRisks().getOrDefault(EntityId.account("acc_3"), 0.0);

        assertThat(rSeed).isEqualTo(1.0);
        assertThat(rHop1).isGreaterThan(rHop2);
        assertThat(rHop2).isGreaterThan(rHop3);
        assertThat(rHop3).isGreaterThan(0.0);
        assertThat(rHop4).isZero(); // depth 4 > maxDepth(3)

        // Replaying the exact same decision against updatedRisks must be a strict no-op (idempotent)
        PropagationResult replay = propagator.propagate(graph, Set.of(seed), res.updatedRisks());
        assertThat(replay.increasedRisks()).isEmpty();
        assertThat(replay.updatedRisks()).isEqualTo(res.updatedRisks());
    }

    @Test
    void neverCrossesSupernodes() {
        GraphConfig lowCapConfig = new GraphConfig(
                GraphConfig.defaultBaseWeights(),
                1_000,
                2, // degree > 2 becomes a supernode
                1.50,
                Duration.ofDays(30),
                Duration.ofMinutes(15),
                2,
                1_000
        );
        var graph = new InMemoryFraudGraphEngine(lowCapConfig);

        // 3 accounts share dev_shared -> degree = 3 > 2 -> supernode!
        graph.applyEvent(evt("e1", "acc_fraud", EntityType.DEVICE, "dev_shared"));
        graph.applyEvent(evt("e2", "acc_innocent_1", EntityType.DEVICE, "dev_shared"));
        graph.applyEvent(evt("e3", "acc_innocent_2", EntityType.DEVICE, "dev_shared"));

        EntityId superDevice = EntityId.of(EntityType.DEVICE, "dev_shared");
        assertThat(graph.findNode(superDevice).orElseThrow().supernode()).isTrue();

        var propagator = new BoundedRiskPropagator(PropagationConfig.defaults());
        PropagationResult res = propagator.propagate(
                graph,
                Set.of(EntityId.account("acc_fraud"), superDevice),
                Map.of()
        );

        assertThat(res.updatedRisks()).containsEntry(EntityId.account("acc_fraud"), 1.0);
        assertThat(res.updatedRisks()).doesNotContainKey(superDevice);
        assertThat(res.updatedRisks()).doesNotContainKey(EntityId.account("acc_innocent_1"));
        assertThat(res.updatedRisks()).doesNotContainKey(EntityId.account("acc_innocent_2"));
    }

    private static EventAccepted evt(String eventId, String accountId, EntityType type, String hash) {
        return new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                eventId,
                EventType.LOGIN_SUCCEEDED,
                T0,
                T0,
                accountId,
                List.of(new HashedIdentifier(type, hash)),
                null,
                null,
                null,
                "corr"
        );
    }
}


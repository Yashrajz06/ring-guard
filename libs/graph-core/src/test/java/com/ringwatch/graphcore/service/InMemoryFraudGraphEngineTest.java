package com.ringwatch.graphcore.service;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.event.ClusterChanged.ChangeType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.model.HashedIdentifier;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.domain.EdgeStrength;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.model.EdgeKey;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.model.GraphEdge;
import com.ringwatch.graphcore.model.GraphSnapshot;
import com.ringwatch.graphcore.response.EventApplyResult;
import com.ringwatch.graphcore.response.RebuildResult;
import com.ringwatch.graphcore.service.impl.InMemoryFraudGraphEngine;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryFraudGraphEngineTest {

    private static final Instant T0 = Instant.parse("2026-11-06T12:00:00Z");

    @Test
    void formsGrowsAndMergesClustersIncrementally() {
        var engine = new InMemoryFraudGraphEngine();

        // 1st account on dev_farm -> singleton account component, no cluster yet
        EventApplyResult r1 = engine.applyEvent(event("e1", "acc_1", T0, id(EntityType.DEVICE, "dev_farm")));
        assertThat(r1.clusterChanges()).isEmpty();
        assertThat(engine.clusterCount()).isZero();

        // 2nd account on dev_farm -> cluster CREATED (cl_000001)
        EventApplyResult r2 = engine.applyEvent(
                event("e2", "acc_2", T0.plusSeconds(10), id(EntityType.DEVICE, "dev_farm")));
        assertThat(r2.clusterChanges()).hasSize(1);
        assertThat(r2.clusterChanges().getFirst().changeType()).isEqualTo(ChangeType.CREATED);
        assertThat(r2.clusterChanges().getFirst().clusterId()).isEqualTo("cl_000001");
        assertThat(r2.clusterChanges().getFirst().accountCount()).isEqualTo(2);

        // Repeat login on same (acc_1, dev_farm) -> refreshes edge count, no membership change
        EventApplyResult rRepeat = engine.applyEvent(
                event("e3", "acc_1", T0.plusSeconds(20), id(EntityType.DEVICE, "dev_farm")));
        assertThat(rRepeat.clusterChanges()).isEmpty();
        GraphEdge refreshed = engine.findEdge(EdgeKey.of("acc_1", EntityId.of(EntityType.DEVICE, "dev_farm")))
                .orElseThrow();
        assertThat(refreshed.count()).isEqualTo(2L);

        // 3rd account on dev_farm -> cluster GREW
        EventApplyResult r3 = engine.applyEvent(
                event("e4", "acc_3", T0.plusSeconds(30), id(EntityType.DEVICE, "dev_farm")));
        assertThat(r3.clusterChanges()).hasSize(1);
        assertThat(r3.clusterChanges().getFirst().changeType()).isEqualTo(ChangeType.GREW);
        assertThat(r3.clusterChanges().getFirst().accountCount()).isEqualTo(3);

        // Separate pair (acc_4, acc_5) sharing card_stolen -> CREATED (cl_000002)
        engine.applyEvent(event("e5", "acc_4", T0.plusSeconds(40), id(EntityType.CARD, "card_stolen")));
        EventApplyResult rSecond = engine.applyEvent(
                event("e6", "acc_5", T0.plusSeconds(50), id(EntityType.CARD, "card_stolen")));
        assertThat(rSecond.clusterChanges().getFirst().clusterId()).isEqualTo("cl_000002");
        assertThat(engine.clusterCount()).isEqualTo(2);

        // Bridge event: acc_3 uses card_stolen -> cl_000001 (3 accs) absorbs cl_000002 (2 accs) -> MERGED!
        EventApplyResult rMerge = engine.applyEvent(
                event("e7", "acc_3", T0.plusSeconds(60), id(EntityType.CARD, "card_stolen")));
        assertThat(rMerge.clusterChanges()).hasSize(1);
        var merged = rMerge.clusterChanges().getFirst();
        assertThat(merged.changeType()).isEqualTo(ChangeType.MERGED);
        assertThat(merged.clusterId()).isEqualTo("cl_000001");
        assertThat(merged.relatedClusterIds()).containsExactly("cl_000002");
        assertThat(merged.accountCount()).isEqualTo(5);
        assertThat(engine.clusterCount()).isEqualTo(1);

        ClusterView view = engine.findCluster("cl_000001").orElseThrow();
        assertThat(view.accountIds()).containsExactly("acc_1", "acc_2", "acc_3", "acc_4", "acc_5");
    }

    @Test
    void deduplicatesReplayedEventIdsAndHandlesOutOfOrderTimestamps() {
        var engine = new InMemoryFraudGraphEngine();
        Instant tLate = T0.minus(Duration.ofMinutes(30)); // > 15m allowedLatenessWindow

        EventAccepted first = event("e_newer", "acc_1", T0, id(EntityType.DEVICE, "dev_1"));
        EventAccepted outOfOrder = event("e_older", "acc_1", tLate, id(EntityType.DEVICE, "dev_1"));

        engine.applyEvent(first);
        long versionBeforeDup = engine.graphVersion();

        // Duplicate eventId -> strict no-op
        EventApplyResult dup = engine.applyEvent(first);
        assertThat(dup.duplicate()).isTrue();
        assertThat(engine.graphVersion()).isEqualTo(versionBeforeDup);

        // Out-of-order late event -> flagged late, updates firstSeen via min semantics, keeps lastSeen via max
        EventApplyResult lateRes = engine.applyEvent(outOfOrder);
        assertThat(lateRes.duplicate()).isFalse();
        assertThat(lateRes.late()).isTrue();

        GraphEdge edge = engine.findEdge(EdgeKey.of("acc_1", EntityId.of(EntityType.DEVICE, "dev_1"))).orElseThrow();
        assertThat(edge.firstSeen()).isEqualTo(tLate);
        assertThat(edge.lastSeen()).isEqualTo(T0);
        assertThat(edge.count()).isEqualTo(2L);
    }

    @Test
    void campusWifiCreatesZeroClustersUnderWeightedConfigVersusGiantClusterUnderNaive() {
        var weighted = new InMemoryFraudGraphEngine(GraphConfig.defaults());
        var naive = new InMemoryFraudGraphEngine(GraphConfig.naive());

        for (int i = 1; i <= 75; i++) {
            EventAccepted e = event(
                    "wifi_" + i,
                    "student_" + i,
                    T0.plusSeconds(i),
                    id(EntityType.IP, "campus_nat_ip"),
                    id(EntityType.DEVICE, "personal_phone_" + i)
            );
            weighted.applyEvent(e);
            naive.applyEvent(e);
        }

        // Weighted engine marks campus_nat_ip as a supernode and keeps all 75 students unclustered
        EntityId campusIp = EntityId.of(EntityType.IP, "campus_nat_ip");
        assertThat(weighted.findNode(campusIp).orElseThrow().supernode()).isTrue();
        assertThat(weighted.supernodeCount()).isEqualTo(1);
        assertThat(weighted.clusterCount()).isZero();

        // Naive engine merges all 75 innocent students into a single 75-account false-positive cluster
        assertThat(naive.clusterCount()).isEqualTo(1);
        assertThat(naive.allClusters().getFirst().accountCount()).isEqualTo(75);
    }

    @Test
    void supportingIpEdgesRemainVisibleInClusterViewContext() {
        var engine = new InMemoryFraudGraphEngine();
        engine.applyEvent(event("e1", "acc_1", T0,
                id(EntityType.DEVICE, "dev_shared"), id(EntityType.IP, "ip_shared")));
        engine.applyEvent(event("e2", "acc_2", T0.plusSeconds(5),
                id(EntityType.DEVICE, "dev_shared"), id(EntityType.IP, "ip_shared")));

        ClusterView cluster = engine.findCluster("cl_000001").orElseThrow();
        assertThat(cluster.strongEdges()).hasSize(2)
                .allMatch(e -> e.strength() == EdgeStrength.STRONG && e.identifierType() == EntityType.DEVICE);
        assertThat(cluster.supportingEdges()).hasSize(2)
                .allMatch(e -> e.strength() == EdgeStrength.SUPPORTING && e.identifierType() == EntityType.IP);
    }

    @Test
    void rebuildExpiresOldBridgeEdgeAndSplitsCluster() {
        var engine = new InMemoryFraudGraphEngine();

        // Day 0: Bridge card links acc_2 and acc_3
        engine.applyEvent(event("b1", "acc_2", T0, id(EntityType.CARD, "card_bridge")));
        engine.applyEvent(event("b2", "acc_3", T0, id(EntityType.CARD, "card_bridge")));

        // Day 20 (still active at Day 35): Sub-ring A (acc_1, acc_2 on dev_A) and Sub-ring B (acc_3, acc_4 on dev_B)
        Instant day20 = T0.plus(Duration.ofDays(20));
        engine.applyEvent(event("a1", "acc_1", day20, id(EntityType.DEVICE, "dev_A")));
        engine.applyEvent(event("a2", "acc_2", day20, id(EntityType.DEVICE, "dev_A")));
        engine.applyEvent(event("c1", "acc_3", day20, id(EntityType.DEVICE, "dev_B")));
        engine.applyEvent(event("c2", "acc_4", day20, id(EntityType.DEVICE, "dev_B")));

        // Before rebuild: union-find holds all 4 accounts in 1 merged cluster
        assertThat(engine.clusterCount()).isEqualTo(1);
        assertThat(engine.findCluster("cl_000001").orElseThrow().accountCount()).isEqualTo(4);

        // Day 35 (> 30d expiry for Day 0 bridge edges, while Day 20 edges are only 15d old)
        Instant day35 = T0.plus(Duration.ofDays(35));
        RebuildResult rebuild = engine.rebuild(day35);

        assertThat(rebuild.prunedEdgeCount()).isEqualTo(2);
        assertThat(rebuild.activeClusterCount()).isEqualTo(2);
        assertThat(rebuild.clusterChanges())
                .extracting(c -> c.changeType())
                .containsExactlyInAnyOrder(ChangeType.SPLIT, ChangeType.CREATED);

        List<Set<String>> accountPartitions = engine.allClusters().stream()
                .map(ClusterView::accountIds)
                .toList();
        assertThat(accountPartitions).containsExactlyInAnyOrder(
                Set.of("acc_1", "acc_2"),
                Set.of("acc_3", "acc_4")
        );

        // Day 60: everything expires -> both clusters DISSOLVED
        RebuildResult dissolve = engine.rebuild(T0.plus(Duration.ofDays(60)));
        assertThat(dissolve.activeClusterCount()).isZero();
        assertThat(dissolve.clusterChanges())
                .hasSize(2)
                .allMatch(c -> c.changeType() == ChangeType.DISSOLVED);
    }

    @Test
    void snapshotJsonRoundTripPlusKafkaReplayMatchesUninterruptedEngine() throws Exception {
        var uninterrupted = new InMemoryFraudGraphEngine();
        List<EventAccepted> batch1 = List.of(
                event("e1", "acc_1", T0, id(EntityType.DEVICE, "dev_1")),
                event("e2", "acc_2", T0.plusSeconds(5), id(EntityType.DEVICE, "dev_1")),
                event("e3", "acc_3", T0.plusSeconds(10), id(EntityType.CARD, "card_1"))
        );
        List<EventAccepted> batch2 = List.of(
                // Includes overlap ("e2", "e3") simulating Kafka replay from snapshot offset!
                batch1.get(1),
                batch1.get(2),
                event("e4", "acc_2", T0.plusSeconds(15), id(EntityType.CARD, "card_1")),
                event("e5", "acc_4", T0.plusSeconds(20), id(EntityType.PHONE, "ph_9"))
        );

        batch1.forEach(uninterrupted::applyEvent);
        String snapshotJson = ContractsJson.mapper().writeValueAsString(uninterrupted.exportSnapshot());

        // Continue uninterrupted engine with only the new events e4, e5
        uninterrupted.applyEvent(batch2.get(2));
        uninterrupted.applyEvent(batch2.get(3));

        // Recover a fresh engine from snapshot JSON + overlapping Kafka replay
        var recovered = new InMemoryFraudGraphEngine();
        GraphSnapshot parsed = ContractsJson.mapper().readValue(snapshotJson, GraphSnapshot.class);
        recovered.restoreSnapshot(parsed);
        batch2.forEach(recovered::applyEvent);

        assertThat(recovered.exportSnapshot()).isEqualTo(uninterrupted.exportSnapshot());
        assertThat(recovered.allClusters()).isEqualTo(uninterrupted.allClusters());
    }

    private static HashedIdentifier id(EntityType type, String hash) {
        return new HashedIdentifier(type, hash);
    }

    private static EventAccepted event(
            String eventId,
            String accountId,
            Instant occurredAt,
            HashedIdentifier... identifiers
    ) {
        return new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                eventId,
                EventType.PAYMENT_ATTEMPTED,
                occurredAt,
                occurredAt,
                accountId,
                List.of(identifiers),
                null,
                null,
                null,
                "corr-" + eventId
        );
    }
}


package com.ringwatch.graphcore.service;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.model.HashedIdentifier;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.model.GraphSnapshot;
import com.ringwatch.graphcore.service.impl.InMemoryFraudGraphEngine;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Provide;
import net.jqwik.api.Property;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Property-based tests verifying spec §8.7 and §18 invariants:
 * <ol>
 *   <li>Shuffling event arrival order within the window converges to identical nodes, edges, and clusters.</li>
 *   <li>Replaying duplicate events (or full stream replay) yields an identical graph.</li>
 * </ol>
 */
class GraphConvergencePropertyTest {

    private static final Instant BASE_TIME = Instant.parse("2026-11-06T12:00:00Z");

    @Property(tries = 80)
    void shuffledArrivalOrderWithinWindowConvergesToIdenticalState(
            @ForAll("eventStreams") List<EventAccepted> orderedStream,
            @ForAll long shuffleSeed
    ) {
        List<EventAccepted> shuffledStream = new ArrayList<>(orderedStream);
        Collections.shuffle(shuffledStream, new Random(shuffleSeed));

        var engineA = new InMemoryFraudGraphEngine();
        var engineB = new InMemoryFraudGraphEngine();

        orderedStream.forEach(engineA::applyEvent);
        shuffledStream.forEach(engineB::applyEvent);

        GraphSnapshot snapA = engineA.exportSnapshot();
        GraphSnapshot snapB = engineB.exportSnapshot();

        // Node and edge states (firstSeen, lastSeen, degree, count, weight, strength) are strictly identical
        assertThat(snapB.nodes()).isEqualTo(snapA.nodes());
        assertThat(snapB.edges()).isEqualTo(snapA.edges());

        // Incremental cluster partitions (default supernode cap = 50 > generated pool of 12 accounts) match
        assertThat(memberPartitions(engineB)).isEqualTo(memberPartitions(engineA));
        assertThat(accountPartitions(engineB)).isEqualTo(accountPartitions(engineA));
    }

    @Property(tries = 60)
    void shuffledArrivalOrderWithSupernodeTransitionsConvergesOnRebuild(
            @ForAll("eventStreams") List<EventAccepted> orderedStream,
            @ForAll long shuffleSeed
    ) {
        // Low supernode cap (3) forces frequent mid-stream supernode transitions
        GraphConfig aggressiveSupernodeConfig = new GraphConfig(
                GraphConfig.defaultBaseWeights(),
                1_000,
                3,
                1.50,
                Duration.ofDays(30),
                Duration.ofMinutes(15),
                2,
                10_000
        );

        List<EventAccepted> shuffledStream = new ArrayList<>(orderedStream);
        Collections.shuffle(shuffledStream, new Random(shuffleSeed));

        var engineA = new InMemoryFraudGraphEngine(aggressiveSupernodeConfig);
        var engineB = new InMemoryFraudGraphEngine(aggressiveSupernodeConfig);

        orderedStream.forEach(engineA::applyEvent);
        shuffledStream.forEach(engineB::applyEvent);

        Instant rebuildAt = BASE_TIME.plus(Duration.ofHours(2));
        engineA.rebuild(rebuildAt);
        engineB.rebuild(rebuildAt);

        assertThat(engineB.exportSnapshot().nodes()).isEqualTo(engineA.exportSnapshot().nodes());
        assertThat(engineB.exportSnapshot().edges()).isEqualTo(engineA.exportSnapshot().edges());
        assertThat(memberPartitions(engineB)).isEqualTo(memberPartitions(engineA));
        assertThat(accountPartitions(engineB)).isEqualTo(accountPartitions(engineA));
    }

    @Property(tries = 60)
    void replayingStreamTwiceProducesIdenticalGraph(
            @ForAll("eventStreams") List<EventAccepted> stream
    ) {
        var once = new InMemoryFraudGraphEngine();
        var twice = new InMemoryFraudGraphEngine();

        stream.forEach(once::applyEvent);

        stream.forEach(twice::applyEvent);
        stream.forEach(twice::applyEvent); // Full duplicate replay

        assertThat(twice.exportSnapshot()).isEqualTo(once.exportSnapshot());
        assertThat(twice.allClusters()).isEqualTo(once.allClusters());
    }

    @Provide
    Arbitrary<List<EventAccepted>> eventStreams() {
        Arbitrary<String> accounts = Arbitraries.integers().between(1, 12).map(i -> "acc_" + i);
        Arbitrary<HashedIdentifier> devices = Arbitraries.integers().between(1, 5)
                .map(i -> new HashedIdentifier(EntityType.DEVICE, "dev_hash_" + i));
        Arbitrary<HashedIdentifier> cards = Arbitraries.integers().between(1, 5)
                .map(i -> new HashedIdentifier(EntityType.CARD, "card_hash_" + i));
        Arbitrary<HashedIdentifier> ips = Arbitraries.integers().between(1, 3)
                .map(i -> new HashedIdentifier(EntityType.IP, "ip_hash_" + i));

        Arbitrary<List<HashedIdentifier>> idLists = Combinators.combine(
                devices, cards.injectNull(0.4), ips.injectNull(0.3)
        ).as((dev, card, ip) -> {
            List<HashedIdentifier> list = new ArrayList<>(3);
            list.add(dev);
            if (card != null) {
                list.add(card);
            }
            if (ip != null) {
                list.add(ip);
            }
            return list;
        });

        // Offsets within a 10-minute window (< 15-minute allowedLatenessWindow)
        Arbitrary<Long> secondOffsets = Arbitraries.longs().between(0L, 600L);

        record RawSpec(String acc, List<HashedIdentifier> ids, long offsetSec) {}

        Arbitrary<RawSpec> specs = Combinators.combine(accounts, idLists, secondOffsets).as(RawSpec::new);

        return specs.list().ofMinSize(4).ofMaxSize(35).map(list -> {
            List<EventAccepted> events = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                RawSpec s = list.get(i);
                Instant t = BASE_TIME.plusSeconds(s.offsetSec());
                events.add(new EventAccepted(
                        EventAccepted.CURRENT_VERSION,
                        "evt_" + (i + 1),
                        EventType.PAYMENT_ATTEMPTED,
                        t,
                        t,
                        s.acc(),
                        s.ids(),
                        null,
                        null,
                        null,
                        "corr_" + (i + 1)
                ));
            }
            return events;
        });
    }

    private static Set<Set<EntityId>> memberPartitions(FraudGraphEngine engine) {
        return engine.allClusters().stream()
                .map(ClusterView::members)
                .collect(Collectors.toSet());
    }

    private static Set<Set<String>> accountPartitions(FraudGraphEngine engine) {
        return engine.allClusters().stream()
                .map(ClusterView::accountIds)
                .collect(Collectors.toSet());
    }
}


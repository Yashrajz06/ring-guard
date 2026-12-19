package com.ringwatch.graphbuilder.controller;

import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.model.HashedIdentifier;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.graphbuilder.repository.AccountActivityRecordRepository;
import com.ringwatch.graphbuilder.repository.ClusterMemberRepository;
import com.ringwatch.graphbuilder.repository.ClusterOutboxRepository;
import com.ringwatch.graphbuilder.repository.ClusterRecordRepository;
import com.ringwatch.graphbuilder.repository.GraphEdgeRepository;
import com.ringwatch.graphbuilder.repository.GraphEntityRepository;
import com.ringwatch.graphbuilder.repository.SnapshotRecordRepository;
import com.ringwatch.graphbuilder.service.GraphCoordinatorService;
import com.ringwatch.graphbuilder.service.GraphEventConsumer;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.service.FraudGraphEngine;
import com.ringwatch.graphcore.service.impl.InMemoryFraudGraphEngine;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GraphSnapshotAndAblationTest {

    private static final Logger log = LoggerFactory.getLogger(GraphSnapshotAndAblationTest.class);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GraphEventConsumer eventConsumer;

    @Autowired
    private GraphCoordinatorService coordinatorService;

    @Autowired
    private SnapshotRecordRepository snapshotRepository;

    @Autowired
    private GraphEntityRepository entityRepository;

    @Autowired
    private GraphEdgeRepository edgeRepository;

    @Autowired
    private ClusterRecordRepository clusterRepository;

    @Autowired
    private ClusterMemberRepository clusterMemberRepository;

    @Autowired
    private ClusterOutboxRepository clusterOutboxRepository;

    @Autowired
    private AccountActivityRecordRepository accountActivityRepository;

    @Autowired
    private IdentifierHasher hasher;

    @BeforeEach
    void resetState() {
        snapshotRepository.deleteAll();
        clusterMemberRepository.deleteAll();
        clusterRepository.deleteAll();
        clusterOutboxRepository.deleteAll();
        edgeRepository.deleteAll();
        entityRepository.deleteAll();
        accountActivityRepository.deleteAll();
        coordinatorService.clearInMemoryState();
    }

    @Test
    void snapshotExportCrashRestoreAndIdempotentKafkaOffsetReplayConvergeToIdenticalState() throws Exception {
        Instant t0 = Instant.parse("2026-11-06T20:00:00Z");
        List<EventAccepted> stream = new ArrayList<>(30);

        for (int i = 0; i < 30; i++) {
            stream.add(new EventAccepted(
                    EventAccepted.CURRENT_VERSION,
                    "evt_snap_" + i,
                    EventType.PAYMENT_SUCCEEDED,
                    t0.plusSeconds(i * 10L),
                    t0.plusSeconds(i * 10L + 1),
                    String.format("snap_ring_acc_%02d", i % 15),
                    List.of(
                            hashed(EntityType.DEVICE, "snap_dev_" + (i % 2)),
                            hashed(EntityType.CARD, "snap_card_0")
                    ),
                    new BigDecimal("1000.00"),
                    "INR",
                    null,
                    "cid-snap-" + i
            ));
        }

        // 1. Ingest offsets 0..19 and export S3/local snapshot at offset 19
        for (int offset = 0; offset < 20; offset++) {
            emitAtOffset(stream.get(offset), offset);
        }

        mockMvc.perform(post("/v1/graph/snapshots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kafka_offset").value(19))
                .andExpect(jsonPath("$.cluster_count").value(1));

        // 2. Continue ingesting offsets 20..29 and record uninterrupted ground-truth stats
        for (int offset = 20; offset < 30; offset++) {
            emitAtOffset(stream.get(offset), offset);
        }

        int expectedNodes = coordinatorService.getStats().nodeCount();
        int expectedEdges = coordinatorService.getStats().edgeCount();
        var uninterruptedCluster = coordinatorService.getClusterDetail("cl_000001");

        // 3. Simulate crash -> wipe memory -> restore snapshot at offset 19 -> replay offsets 15..29 (with 5 overlapping events)
        coordinatorService.clearInMemoryState();
        mockMvc.perform(post("/v1/graph/snapshots/restore"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kafka_offset").value(19));

        for (int offset = 15; offset < 30; offset++) {
            emitAtOffset(stream.get(offset), offset);
        }

        // Verify post-recovery state is identical and overlapping events 15..19 were not double-counted
        assertThat(coordinatorService.getStats().nodeCount()).isEqualTo(expectedNodes);
        assertThat(coordinatorService.getStats().edgeCount()).isEqualTo(expectedEdges);
        var recoveredCluster = coordinatorService.getClusterDetail("cl_000001");
        assertThat(recoveredCluster.accountIds()).isEqualTo(uninterruptedCluster.accountIds());
        assertThat(recoveredCluster.totalPayments()).isEqualTo(30L);

        mockMvc.perform(get("/v1/graph/snapshots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void ablationComparisonProvesWeightedSupernodeGraphOutperformsNaiveGraph() {
        Instant t0 = Instant.parse("2026-11-06T12:00:00Z");
        List<EventAccepted> workload = new ArrayList<>();
        Set<String> groundTruthFraudAccounts = new HashSet<>();
        Set<String> hardNegativeAccounts = new HashSet<>();

        // 100 normal users
        for (int i = 0; i < 100; i++) {
            workload.add(new EventAccepted(
                    1, "abl_norm_" + i, EventType.LOGIN_SUCCEEDED, t0.plusSeconds(i), t0.plusSeconds(i),
                    "norm_" + i,
                    List.of(hashed(EntityType.DEVICE, "nd_" + i), hashed(EntityType.IP, "192.0.2." + i)),
                    null, null, null, null
            ));
        }

        // Hard negative 1: 65 campus Wi-Fi students on 1 IP
        for (int i = 0; i < 65; i++) {
            String acc = "campus_" + i;
            hardNegativeAccounts.add(acc);
            workload.add(new EventAccepted(
                    1, "abl_camp_" + i, EventType.LOGIN_SUCCEEDED, t0.plusSeconds(200 + i), t0.plusSeconds(200 + i),
                    acc,
                    List.of(hashed(EntityType.DEVICE, "cd_" + i), hashed(EntityType.IP, "198.51.100.1")),
                    null, null, null, null
            ));
        }

        // Hard negative 2: 25 office Wi-Fi employees on 1 IP
        for (int i = 0; i < 25; i++) {
            String acc = "office_" + i;
            hardNegativeAccounts.add(acc);
            workload.add(new EventAccepted(
                    1, "abl_off_" + i, EventType.LOGIN_SUCCEEDED, t0.plusSeconds(400 + i), t0.plusSeconds(400 + i),
                    acc,
                    List.of(hashed(EntityType.DEVICE, "od_" + i), hashed(EntityType.IP, "203.0.113.1")),
                    null, null, null, null
            ));
        }

        // 4 Fraud Rings: Account Farm (25), Card Testing (12), Mule Network (10), Slow-Burn Ring (15) = 62 fraud accounts
        int[] ringSizes = {25, 12, 10, 15};
        for (int r = 0; r < ringSizes.length; r++) {
            int size = ringSizes[r];
            for (int i = 0; i < size; i++) {
                String acc = "fraud_r" + r + "_" + i;
                groundTruthFraudAccounts.add(acc);
                workload.add(new EventAccepted(
                        1, "abl_fr_" + r + "_" + i, EventType.PAYMENT_SUCCEEDED, t0.plusSeconds(600 + i), t0.plusSeconds(600 + i),
                        acc,
                        List.of(
                                hashed(EntityType.DEVICE, "fr_dev_" + r + "_" + (i % 2)),
                                hashed(EntityType.CARD, "fr_card_" + r + "_0"),
                                hashed(EntityType.IP, "198.51.100.1") // overlaps with campus Wi-Fi!
                        ),
                        new BigDecimal("999.00"), "INR", null, null
                ));
            }
        }

        FraudGraphEngine weightedEngine = new InMemoryFraudGraphEngine(GraphConfig.defaults());
        FraudGraphEngine naiveEngine = new InMemoryFraudGraphEngine(GraphConfig.naive());

        for (EventAccepted ev : workload) {
            weightedEngine.applyEvent(ev);
            naiveEngine.applyEvent(ev);
        }

        AblationMetrics weightedMetrics = evaluate(weightedEngine, groundTruthFraudAccounts, hardNegativeAccounts);
        AblationMetrics naiveMetrics = evaluate(naiveEngine, groundTruthFraudAccounts, hardNegativeAccounts);

        log.info(
                "[RINGWATCH-ABLATION-REPORT] weighted={clusters={}, precision={}, recall={}, f1={}, hardNegFpr={}} vs naive={clusters={}, precision={}, recall={}, f1={}, hardNegFpr={}}",
                weightedMetrics.clusterCount(),
                weightedMetrics.precision(),
                weightedMetrics.recall(),
                weightedMetrics.f1(),
                weightedMetrics.hardNegativeFpr(),
                naiveMetrics.clusterCount(),
                naiveMetrics.precision(),
                naiveMetrics.recall(),
                naiveMetrics.f1(),
                naiveMetrics.hardNegativeFpr()
        );

        // Weighted + supernode achieves 100% precision, 100% recall, and 0% hard-negative FPR on Wi-Fi supernodes
        assertThat(weightedMetrics.clusterCount()).isEqualTo(4);
        assertThat(weightedMetrics.precision()).isEqualTo(1.0);
        assertThat(weightedMetrics.recall()).isEqualTo(1.0);
        assertThat(weightedMetrics.hardNegativeFpr()).isEqualTo(0.0);

        // Naive unweighted graph without supernode cap merges all 90 Wi-Fi accounts into giant false clusters (100% hard-neg FPR)
        assertThat(naiveMetrics.hardNegativeFpr()).isEqualTo(1.0);
        assertThat(naiveMetrics.precision()).isLessThan(0.45);
    }

    private record AblationMetrics(
            int clusterCount,
            double precision,
            double recall,
            double f1,
            double hardNegativeFpr
    ) {}

    private static AblationMetrics evaluate(
            FraudGraphEngine engine,
            Set<String> fraudAccounts,
            Set<String> hardNegativeAccounts
    ) {
        Set<String> clusteredAccounts = new HashSet<>();
        for (ClusterView c : engine.allClusters()) {
            clusteredAccounts.addAll(c.accountIds());
        }
        int tp = 0;
        for (String acc : clusteredAccounts) {
            if (fraudAccounts.contains(acc)) {
                tp++;
            }
        }
        int fp = clusteredAccounts.size() - tp;
        int fn = fraudAccounts.size() - tp;
        int hardNegFp = 0;
        for (String hn : hardNegativeAccounts) {
            if (clusteredAccounts.contains(hn)) {
                hardNegFp++;
            }
        }
        double precision = clusteredAccounts.isEmpty() ? 1.0 : (double) tp / (tp + fp);
        double recall = fraudAccounts.isEmpty() ? 1.0 : (double) tp / (tp + fn);
        double f1 = (precision + recall) == 0.0 ? 0.0 : 2.0 * precision * recall / (precision + recall);
        double hnFpr = hardNegativeAccounts.isEmpty() ? 0.0 : (double) hardNegFp / hardNegativeAccounts.size();
        return new AblationMetrics(engine.clusterCount(), round4(precision), round4(recall), round4(f1), round4(hnFpr));
    }

    private static double round4(double v) {
        return Math.round(v * 10_000.0) / 10_000.0;
    }

    private void emitAtOffset(EventAccepted event, long offset) throws Exception {
        String json = ContractsJson.mapper().writeValueAsString(event);
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                KafkaTopics.EVENTS_ACCEPTED,
                0,
                offset,
                event.accountId(),
                json
        );
        eventConsumer.onAcceptedEvent(record);
    }

    private HashedIdentifier hashed(EntityType type, String raw) {
        return new HashedIdentifier(type, hasher.hash(type, raw));
    }
}


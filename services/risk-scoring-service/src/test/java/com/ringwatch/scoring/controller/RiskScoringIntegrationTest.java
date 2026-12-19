package com.ringwatch.scoring.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.Decision;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.event.AlertRaised;
import com.ringwatch.contracts.event.CaseDecisionMade;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.graphcore.domain.EdgeStrength;
import com.ringwatch.scoring.repository.AlertOutboxRepository;
import com.ringwatch.scoring.repository.ClusterScoreRepository;
import com.ringwatch.scoring.repository.EntityRiskRepository;
import com.ringwatch.scoring.repository.PatternWeightRepository;
import com.ringwatch.scoring.repository.ProcessedScoringEventRepository;
import com.ringwatch.scoring.response.GraphClusterDetailPayload;
import com.ringwatch.scoring.response.GraphClusterDetailPayload.AccountActivityItem;
import com.ringwatch.scoring.response.GraphClusterDetailPayload.ClusterMemberItem;
import com.ringwatch.scoring.response.GraphSubgraphPayload;
import com.ringwatch.scoring.response.GraphSubgraphPayload.SubgraphEdge;
import com.ringwatch.scoring.response.GraphSubgraphPayload.SubgraphNode;
import com.ringwatch.scoring.service.AlertOutboxRelayService;
import com.ringwatch.scoring.service.GraphBuilderClient;
import com.ringwatch.scoring.service.ScoringKafkaConsumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskScoringIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScoringKafkaConsumer kafkaConsumer;

    @Autowired
    private AlertOutboxRelayService alertOutboxRelayService;

    @Autowired
    private ClusterScoreRepository clusterScoreRepository;

    @Autowired
    private EntityRiskRepository entityRiskRepository;

    @Autowired
    private PatternWeightRepository patternWeightRepository;

    @Autowired
    private ProcessedScoringEventRepository processedEventRepository;

    @Autowired
    private AlertOutboxRepository alertOutboxRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private GraphBuilderClient graphBuilderClient;

    @MockitoBean
    private KafkaTemplate<String, String> scoringKafkaTemplate;

    private final AtomicLong offsetSeq = new AtomicLong(0L);

    @BeforeEach
    void resetState() {
        alertOutboxRepository.deleteAll();
        clusterScoreRepository.deleteAll();
        entityRiskRepository.deleteAll();
        patternWeightRepository.deleteAll();
        processedEventRepository.deleteAll();
        reset(graphBuilderClient, scoringKafkaTemplate);
    }

    @Test
    void scoresAccountFarmRaisesAlertIgnoresFamilyHardNegativeAndDropsStaleGraphVersions() throws Exception {
        Instant t0 = Instant.parse("2026-11-06T12:00:00Z");

        // 1. Family hard negative: 3 accounts sharing 1 device & 1 card, created 15 days apart, 0 chargebacks
        GraphClusterDetailPayload familyDetail = buildFamilyClusterDetail("cl_family_01", t0);
        when(graphBuilderClient.fetchClusterDetail("cl_family_01")).thenReturn(Optional.of(familyDetail));
        when(graphBuilderClient.fetchClusterSubgraph(eq("cl_family_01"), anyInt())).thenReturn(Optional.empty());

        emitClusterChanged(new ClusterChanged(
                ClusterChanged.CURRENT_VERSION,
                "cc_family_1",
                "cl_family_01",
                ClusterChanged.ChangeType.CREATED,
                5,
                3,
                List.of(),
                "evt_fam_3",
                t0,
                10L,
                t0.plusSeconds(1)
        ));

        mockMvc.perform(get("/v1/clusters/cl_family_01/explanation")
                        .header("X-Correlation-Id", "cid-fam"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "cid-fam"))
                .andExpect(jsonPath("$.cluster_id").value("cl_family_01"))
                .andExpect(jsonPath("$.alert_raised").value(false));

        assertThat(alertOutboxRepository.count()).isZero();

        // 2. Account Farm ring: 25 accounts created within 15 minutes sharing 3 devices & 2 cards, 2 chargebacks
        GraphClusterDetailPayload farmDetail = buildFarmClusterDetail("cl_farm_01", 20L, t0);
        when(graphBuilderClient.fetchClusterDetail("cl_farm_01")).thenReturn(Optional.of(farmDetail));
        when(graphBuilderClient.fetchClusterSubgraph(eq("cl_farm_01"), anyInt())).thenReturn(Optional.empty());

        Instant triggerReceivedAt = t0.plusSeconds(400);
        ClusterChanged farmCreated = new ClusterChanged(
                ClusterChanged.CURRENT_VERSION,
                "cc_farm_20",
                "cl_farm_01",
                ClusterChanged.ChangeType.CREATED,
                30,
                25,
                List.of(),
                "evt_farm_24",
                triggerReceivedAt,
                20L,
                triggerReceivedAt.plusMillis(15)
        );
        emitClusterChanged(farmCreated);

        // Replay duplicate event + out-of-order stale version (graphVersion=15 < 20) -> both must be ignored
        emitClusterChanged(farmCreated);
        emitClusterChanged(new ClusterChanged(
                ClusterChanged.CURRENT_VERSION,
                "cc_farm_stale_15",
                "cl_farm_01",
                ClusterChanged.ChangeType.GREW,
                20,
                15,
                List.of(),
                "evt_farm_14",
                t0.plusSeconds(200),
                15L,
                t0.plusSeconds(201)
        ));

        assertThat(clusterScoreRepository.findByClusterIdOrderByComputedAtDescIdDesc("cl_farm_01")).hasSize(1);

        MvcResult expResult = mockMvc.perform(get("/v1/clusters/cl_farm_01/explanation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cluster_id").value("cl_farm_01"))
                .andExpect(jsonPath("$.alert_raised").value(true))
                .andExpect(jsonPath("$.account_count").value(25))
                .andExpect(jsonPath("$.ranked_reasons.length()").value(8))
                .andExpect(jsonPath("$.score_history.length()").value(1))
                .andReturn();

        JsonNode expJson = objectMapper.readTree(expResult.getResponse().getContentAsString());
        double farmScore = expJson.path("score").asDouble();
        assertThat(farmScore).isGreaterThanOrEqualTo(0.85);
        assertThat(expJson.path("features").path("accounts_per_device").asDouble()).isEqualTo(1.0);
        assertThat(expJson.path("features").path("creation_burst").asDouble()).isEqualTo(1.0);
        assertThat(expJson.path("features").path("chargeback_rate").asDouble()).isEqualTo(1.0);

        // Relay pending alert outbox to Kafka topic rw.alerts.raised
        @SuppressWarnings("unchecked")
        SendResult<String, String> okResult = mock(SendResult.class);
        when(scoringKafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(okResult));

        assertThat(alertOutboxRelayService.relayPendingAlerts()).isEqualTo(1);

        ArgumentCaptor<String> topicCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(scoringKafkaTemplate).send(topicCaptor.capture(), keyCaptor.capture(), payloadCaptor.capture());

        assertThat(topicCaptor.getValue()).isEqualTo(KafkaTopics.ALERTS_RAISED);
        assertThat(keyCaptor.getValue()).isEqualTo("cl_farm_01");

        AlertRaised alert = ContractsJson.mapper().readValue(payloadCaptor.getValue(), AlertRaised.class);
        assertThat(alert.clusterId()).isEqualTo("cl_farm_01");
        assertThat(alert.score()).isEqualTo(farmScore);
        assertThat(alert.accountCount()).isEqualTo(25);
        assertThat(alert.triggeringEventId()).isEqualTo("evt_farm_24");
        assertThat(alert.triggeringEventReceivedAt()).isEqualTo(triggerReceivedAt);
        assertThat(alert.topReasons()).isNotEmpty();
    }

    @Test
    void analystFeedbackLoopPropagatesConfirmedFraudRiskBlocksAtSupernodesAndDownWeightsDismissedPatterns() throws Exception {
        Instant t0 = Instant.parse("2026-11-06T16:00:00Z");

        // Small 3-account cluster (cl_small_01) with 1 shared device + 1 campus Wi-Fi supernode IP connecting acc_99
        GraphClusterDetailPayload smallDetail = buildFamilyClusterDetail("cl_small_01", t0);
        GraphSubgraphPayload smallSubgraph = new GraphSubgraphPayload(
                "cl_small_01",
                6,
                5,
                120,
                false,
                List.of(
                        new SubgraphNode("ACCOUNT:fam_acc_0", EntityType.ACCOUNT, "fam_acc_0", "fam_acc_0", 2, false, true, t0, t0),
                        new SubgraphNode("ACCOUNT:fam_acc_1", EntityType.ACCOUNT, "fam_acc_1", "fam_acc_1", 1, false, true, t0, t0),
                        new SubgraphNode("ACCOUNT:fam_acc_2", EntityType.ACCOUNT, "fam_acc_2", "fam_acc_2", 1, false, true, t0, t0),
                        new SubgraphNode("DEVICE:dev_shared_hash", EntityType.DEVICE, "dev_shared_hash", "device:dev_shar…", 3, false, true, t0, t0),
                        new SubgraphNode("IP:ip_super_hash", EntityType.IP, "ip_super_hash", "ip:ip_super…", 85, true, false, t0, t0),
                        new SubgraphNode("ACCOUNT:innocent_student_99", EntityType.ACCOUNT, "innocent_student_99", "innocent_student_99", 1, false, false, t0, t0)
                ),
                List.of(
                        new SubgraphEdge("ACCOUNT:fam_acc_0", "DEVICE:dev_shared_hash", EntityType.DEVICE, 5.20, 3, EdgeStrength.STRONG, t0, t0),
                        new SubgraphEdge("ACCOUNT:fam_acc_1", "DEVICE:dev_shared_hash", EntityType.DEVICE, 5.20, 2, EdgeStrength.STRONG, t0, t0),
                        new SubgraphEdge("ACCOUNT:fam_acc_2", "DEVICE:dev_shared_hash", EntityType.DEVICE, 5.20, 2, EdgeStrength.STRONG, t0, t0),
                        new SubgraphEdge("ACCOUNT:fam_acc_0", "IP:ip_super_hash", EntityType.IP, 0.30, 1, EdgeStrength.SUPPORTING, t0, t0),
                        new SubgraphEdge("ACCOUNT:innocent_student_99", "IP:ip_super_hash", EntityType.IP, 0.30, 1, EdgeStrength.SUPPORTING, t0, t0)
                )
        );

        when(graphBuilderClient.fetchClusterDetail("cl_small_01")).thenReturn(Optional.of(smallDetail));
        when(graphBuilderClient.fetchClusterSubgraph(eq("cl_small_01"), anyInt())).thenReturn(Optional.of(smallSubgraph));

        // Initial score before analyst confirmation is below alert threshold (< 0.65)
        emitClusterChanged(new ClusterChanged(
                ClusterChanged.CURRENT_VERSION,
                "cc_small_1",
                "cl_small_01",
                ClusterChanged.ChangeType.CREATED,
                4,
                3,
                List.of(),
                "evt_s_1",
                t0,
                1L,
                t0
        ));

        MvcResult beforeRes = mockMvc.perform(get("/v1/clusters/cl_small_01/explanation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alert_raised").value(false))
                .andReturn();
        double scoreBefore = objectMapper.readTree(beforeRes.getResponse().getContentAsString()).path("score").asDouble();
        assertThat(scoreBefore).isLessThan(0.65);

        // Analyst confirms fraud on ACCOUNT:fam_acc_0 -> risk propagates to DEVICE:dev_shared_hash (hop 1)
        // and ACCOUNT:fam_acc_1 / fam_acc_2 (hop 2), but NEVER crosses supernode IP:ip_super_hash!
        emitCaseDecision(new CaseDecisionMade(
                CaseDecisionMade.CURRENT_VERSION,
                "dec_confirm_1",
                "case_101",
                "alt_101",
                "cl_small_01",
                Decision.CONFIRMED_FRAUD,
                "analyst_priya",
                List.of("ACCOUNT:fam_acc_0"),
                List.of("SHARED_DEVICES"),
                t0.plusSeconds(60)
        ));

        // Seed account has risk = 1.0
        mockMvc.perform(get("/v1/entities/ACCOUNT/fam_acc_0/risk"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.risk").value(1.0))
                .andExpect(jsonPath("$.source").value("CONFIRMED_FRAUD:case_101"));

        // Shared device (hop 1) and neighbor account fam_acc_1 (hop 2) received decayed risk > 0
        MvcResult devRiskRes = mockMvc.perform(get("/v1/entities/DEVICE/dev_shared_hash/risk"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("PROPAGATED_FROM:case_101"))
                .andReturn();
        double devRisk = objectMapper.readTree(devRiskRes.getResponse().getContentAsString()).path("risk").asDouble();
        assertThat(devRisk).isGreaterThan(0.35);

        MvcResult neighborAccRiskRes = mockMvc.perform(get("/v1/entities/ACCOUNT/fam_acc_1/risk"))
                .andExpect(status().isOk())
                .andReturn();
        double neighborAccRisk = objectMapper.readTree(neighborAccRiskRes.getResponse().getContentAsString()).path("risk").asDouble();
        assertThat(neighborAccRisk).isGreaterThan(0.10);

        // Supernode IP and innocent student sharing that IP have 0.0 risk!
        mockMvc.perform(get("/v1/entities/IP/ip_super_hash/risk"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.risk").value(0.0));

        mockMvc.perform(get("/v1/entities/ACCOUNT/innocent_student_99/risk"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.risk").value(0.0));

        // Cluster cl_small_01 was automatically re-scored with confirmed_fraud_neighbors = 1.0 -> crosses threshold!
        MvcResult afterRes = mockMvc.perform(get("/v1/clusters/cl_small_01/explanation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alert_raised").value(true))
                .andExpect(jsonPath("$.score_history.length()").value(2))
                .andReturn();
        double scoreAfter = objectMapper.readTree(afterRes.getResponse().getContentAsString()).path("score").asDouble();
        assertThat(scoreAfter).isGreaterThanOrEqualTo(0.65);

        // Part B: Analyst DISMISSED decisions down-weight pattern multiplier, bounded by min-pattern-multiplier (0.50)
        for (int i = 0; i < 12; i++) {
            emitCaseDecision(new CaseDecisionMade(
                    CaseDecisionMade.CURRENT_VERSION,
                    "dec_dismiss_" + i,
                    "case_20" + i,
                    "alt_20" + i,
                    null,
                    Decision.DISMISSED,
                    "analyst_rahul",
                    List.of(),
                    List.of("SHARED_DEVICES"),
                    t0.plusSeconds(120 + i)
            ));
        }

        MvcResult weightsRes = mockMvc.perform(get("/v1/scoring/weights"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode weightsArray = objectMapper.readTree(weightsRes.getResponse().getContentAsString());
        JsonNode sharedDevicesWeight = null;
        for (JsonNode w : weightsArray) {
            if ("SHARED_DEVICES".equals(w.path("reason_code").asText())) {
                sharedDevicesWeight = w;
            }
        }
        assertThat(sharedDevicesWeight).isNotNull();
        assertThat(sharedDevicesWeight.path("dismissal_count").asLong()).isEqualTo(12L);
        assertThat(sharedDevicesWeight.path("multiplier").asDouble()).isEqualTo(0.50);
    }

    private void emitClusterChanged(ClusterChanged event) throws Exception {
        String json = ContractsJson.mapper().writeValueAsString(event);
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                KafkaTopics.CLUSTERS_CHANGED,
                0,
                offsetSeq.getAndIncrement(),
                event.clusterId(),
                json
        );
        kafkaConsumer.onClusterChanged(record);
    }

    private void emitCaseDecision(CaseDecisionMade decision) throws Exception {
        String json = ContractsJson.mapper().writeValueAsString(decision);
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                KafkaTopics.CASES_DECISIONS,
                0,
                offsetSeq.getAndIncrement(),
                decision.caseId(),
                json
        );
        kafkaConsumer.onCaseDecision(record);
    }

    private static GraphClusterDetailPayload buildFamilyClusterDetail(String clusterId, Instant t0) {
        List<AccountActivityItem> activities = List.of(
                new AccountActivityItem("fam_acc_0", t0.minus(Duration.ofDays(30)), t0.minus(Duration.ofDays(30)), t0, 2, 1, 0, new BigDecimal("500.00")),
                new AccountActivityItem("fam_acc_1", t0.minus(Duration.ofDays(15)), t0.minus(Duration.ofDays(15)), t0, 2, 1, 0, new BigDecimal("500.00")),
                new AccountActivityItem("fam_acc_2", t0, t0, t0, 1, 1, 0, new BigDecimal("500.00"))
        );
        return new GraphClusterDetailPayload(
                clusterId,
                5,
                3,
                List.of("fam_acc_0", "fam_acc_1", "fam_acc_2"),
                List.of(
                        new ClusterMemberItem("ACCOUNT:fam_acc_0", EntityType.ACCOUNT, "fam_acc_0", 2, false, t0.minus(Duration.ofDays(30)), t0),
                        new ClusterMemberItem("ACCOUNT:fam_acc_1", EntityType.ACCOUNT, "fam_acc_1", 2, false, t0.minus(Duration.ofDays(15)), t0),
                        new ClusterMemberItem("ACCOUNT:fam_acc_2", EntityType.ACCOUNT, "fam_acc_2", 2, false, t0, t0),
                        new ClusterMemberItem("DEVICE:dev_shared_hash", EntityType.DEVICE, "dev_shared_hash", 3, false, t0.minus(Duration.ofDays(30)), t0),
                        new ClusterMemberItem("CARD:card_shared_hash", EntityType.CARD, "card_shared_hash", 3, false, t0.minus(Duration.ofDays(30)), t0)
                ),
                5,
                0,
                5.10,
                5.10,
                1,
                1,
                1,
                1,
                5L,
                3L,
                0L,
                new BigDecimal("1500.00"),
                activities,
                10L,
                t0.minus(Duration.ofDays(30)),
                t0
        );
    }

    private static GraphClusterDetailPayload buildFarmClusterDetail(String clusterId, long graphVersion, Instant t0) {
        List<String> accountIds = new ArrayList<>(25);
        List<ClusterMemberItem> members = new ArrayList<>(30);
        List<AccountActivityItem> activities = new ArrayList<>(25);

        for (int i = 0; i < 25; i++) {
            String acc = String.format("farm_acc_%02d", i);
            Instant signup = t0.plusSeconds(i * 20L);
            accountIds.add(acc);
            members.add(new ClusterMemberItem("ACCOUNT:" + acc, EntityType.ACCOUNT, acc, 2, false, signup, signup.plusSeconds(60)));
            activities.add(new AccountActivityItem(
                    acc,
                    signup,
                    signup,
                    signup.plusSeconds(60),
                    1L,
                    1L,
                    i < 2 ? 1L : 0L,
                    new BigDecimal("1500.00")
            ));
        }

        return new GraphClusterDetailPayload(
                clusterId,
                30,
                25,
                accountIds,
                members,
                50,
                25,
                4.80,
                3.60,
                3,
                3,
                2,
                2,
                25L,
                25L,
                2L,
                new BigDecimal("37500.00"),
                activities,
                graphVersion,
                t0,
                t0.plusSeconds(600)
        );
    }
}


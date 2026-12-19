package com.ringwatch.graphbuilder.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.model.HashedIdentifier;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.graphbuilder.domain.ClusterStatus;
import com.ringwatch.graphbuilder.model.ClusterRecordEntity;
import com.ringwatch.graphbuilder.repository.AccountActivityRecordRepository;
import com.ringwatch.graphbuilder.repository.ClusterMemberRepository;
import com.ringwatch.graphbuilder.repository.ClusterOutboxRepository;
import com.ringwatch.graphbuilder.repository.ClusterRecordRepository;
import com.ringwatch.graphbuilder.repository.GraphEdgeRepository;
import com.ringwatch.graphbuilder.repository.GraphEntityRepository;
import com.ringwatch.graphbuilder.service.ClusterOutboxRelayService;
import com.ringwatch.graphbuilder.service.GraphCoordinatorService;
import com.ringwatch.graphbuilder.service.GraphEventConsumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GraphBuilderMilestoneIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GraphEventConsumer eventConsumer;

    @Autowired
    private GraphCoordinatorService coordinatorService;

    @Autowired
    private ClusterOutboxRelayService outboxRelayService;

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

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private KafkaTemplate<String, String> graphKafkaTemplate;

    private final AtomicLong offsetSeq = new AtomicLong(0L);

    @BeforeEach
    void resetState() {
        clusterMemberRepository.deleteAll();
        clusterRepository.deleteAll();
        clusterOutboxRepository.deleteAll();
        edgeRepository.deleteAll();
        entityRepository.deleteAll();
        accountActivityRepository.deleteAll();
        coordinatorService.clearInMemoryState();
        reset(graphKafkaTemplate);
    }

    @Test
    void milestone1DetectsInjectedAccountFarmIgnoresHardNegativesAndServesSubgraphAndRebuild() throws Exception {
        Instant t0 = Instant.parse("2026-11-06T12:00:00Z");

        // 1. 40 normal independent users
        for (int i = 0; i < 40; i++) {
            emit(new EventAccepted(
                    EventAccepted.CURRENT_VERSION,
                    "evt_norm_" + i,
                    EventType.LOGIN_SUCCEEDED,
                    t0.plusSeconds(i * 5L),
                    t0.plusSeconds(i * 5L + 1),
                    "norm_acc_" + i,
                    List.of(
                            hashed(EntityType.DEVICE, "norm_dev_" + i),
                            hashed(EntityType.CARD, "norm_card_" + i),
                            hashed(EntityType.IP, "192.0.2." + (10 + i))
                    ),
                    null,
                    null,
                    null,
                    "cid-norm-" + i
            ));
        }

        // 2. Hard negative A: 65 campus Wi-Fi students sharing one IP (> supernode cap 50)
        String campusIp = "198.51.100.42";
        for (int i = 0; i < 65; i++) {
            emit(new EventAccepted(
                    EventAccepted.CURRENT_VERSION,
                    "evt_campus_" + i,
                    EventType.LOGIN_SUCCEEDED,
                    t0.plusSeconds(300 + i * 2L),
                    t0.plusSeconds(301 + i * 2L),
                    "campus_acc_" + i,
                    List.of(
                            hashed(EntityType.DEVICE, "campus_dev_" + i),
                            hashed(EntityType.IP, campusIp)
                    ),
                    null,
                    null,
                    null,
                    "cid-campus-" + i
            ));
        }

        // 3. Hard negative B: 25 office Wi-Fi employees sharing one IP (< supernode cap, suppressed by low IP IDF weight)
        String officeIp = "203.0.113.77";
        for (int i = 0; i < 25; i++) {
            emit(new EventAccepted(
                    EventAccepted.CURRENT_VERSION,
                    "evt_office_" + i,
                    EventType.LOGIN_SUCCEEDED,
                    t0.plusSeconds(500 + i * 2L),
                    t0.plusSeconds(501 + i * 2L),
                    "office_acc_" + i,
                    List.of(
                            hashed(EntityType.DEVICE, "office_dev_" + i),
                            hashed(EntityType.IP, officeIp)
                    ),
                    null,
                    null,
                    null,
                    "cid-office-" + i
            ));
        }

        // 4. Injected ACCOUNT_FARM ring: 25 accounts created within 15 minutes sharing 3 devices and 2 cards
        EventAccepted samplePaymentForReplay = null;
        for (int i = 0; i < 25; i++) {
            String accountId = String.format("farm_acc_%02d", i);
            String sharedDevice = "farm_dev_" + (i % 3);
            String sharedCard = "farm_card_" + (i % 2);
            Instant signupTime = t0.plusSeconds(900 + i * 20L);

            emit(new EventAccepted(
                    EventAccepted.CURRENT_VERSION,
                    "evt_farm_signup_" + i,
                    EventType.ACCOUNT_CREATED,
                    signupTime,
                    signupTime.plusSeconds(1),
                    accountId,
                    List.of(
                            hashed(EntityType.DEVICE, sharedDevice),
                            hashed(EntityType.IP, campusIp),
                            hashed(EntityType.EMAIL, "ring" + i + "@example.org")
                    ),
                    null,
                    null,
                    null,
                    "cid-farm-signup-" + i
            ));

            EventAccepted payment = new EventAccepted(
                    EventAccepted.CURRENT_VERSION,
                    "evt_farm_pay_" + i,
                    EventType.PAYMENT_SUCCEEDED,
                    signupTime.plusSeconds(60),
                    signupTime.plusSeconds(61),
                    accountId,
                    List.of(
                            hashed(EntityType.DEVICE, sharedDevice),
                            hashed(EntityType.CARD, sharedCard)
                    ),
                    new BigDecimal("1500.00"),
                    "INR",
                    null,
                    "cid-farm-pay-" + i
            );
            emit(payment);
            if (i == 0) {
                samplePaymentForReplay = payment;
            }
        }

        // Two chargebacks inside the ring
        for (int i = 0; i < 2; i++) {
            emit(new EventAccepted(
                    EventAccepted.CURRENT_VERSION,
                    "evt_farm_cb_" + i,
                    EventType.CHARGEBACK_REPORTED,
                    t0.plusSeconds(2_000 + i * 10L),
                    t0.plusSeconds(2_001 + i * 10L),
                    String.format("farm_acc_%02d", i),
                    List.of(hashed(EntityType.CARD, "farm_card_" + (i % 2))),
                    new BigDecimal("1500.00"),
                    "INR",
                    "evt_farm_pay_" + i,
                    "cid-farm-cb-" + i
            ));
        }

        // 5. Replay duplicate payment event -> must be ignored idempotently without double-counting payments
        emit(samplePaymentForReplay);

        // Verify GET /v1/clusters: exactly 1 cluster (the 25-account farm), 0 false clusters from campus/office Wi-Fi
        MvcResult listResult = mockMvc.perform(get("/v1/clusters")
                        .header("X-Correlation-Id", "cid-check-clusters"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "cid-check-clusters"))
                .andExpect(jsonPath("$.total_elements").value(1))
                .andExpect(jsonPath("$.items[0].account_count").value(25))
                .andReturn();

        JsonNode listJson = objectMapper.readTree(listResult.getResponse().getContentAsString());
        String clusterId = listJson.path("items").get(0).path("cluster_id").asText();
        assertThat(clusterId).startsWith("cl_");

        // Verify GET /v1/clusters/{id}: topology + behavioral counters ready for Risk Scoring
        mockMvc.perform(get("/v1/clusters/{id}", clusterId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cluster_id").value(clusterId))
                .andExpect(jsonPath("$.account_count").value(25))
                .andExpect(jsonPath("$.unique_device_count").value(3))
                .andExpect(jsonPath("$.shared_device_count").value(3))
                .andExpect(jsonPath("$.unique_card_count").value(2))
                .andExpect(jsonPath("$.shared_card_count").value(2))
                .andExpect(jsonPath("$.total_payments").value(25))
                .andExpect(jsonPath("$.total_chargebacks").value(2))
                .andExpect(jsonPath("$.account_activities.length()").value(25));

        // Verify GET /v1/clusters/{id}/graph?maxNodes=10: capped subgraph prioritizes shared hubs + accounts
        MvcResult cappedGraphResult = mockMvc.perform(get("/v1/clusters/{id}/graph", clusterId)
                        .param("maxNodes", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cluster_id").value(clusterId))
                .andExpect(jsonPath("$.max_nodes_applied").value(10))
                .andExpect(jsonPath("$.truncated").value(true))
                .andExpect(jsonPath("$.nodes.length()").value(10))
                .andReturn();

        JsonNode cappedGraph = objectMapper.readTree(cappedGraphResult.getResponse().getContentAsString());
        assertThat(cappedGraph.path("edges").size()).isGreaterThan(0);

        // Verify full subgraph includes campus Wi-Fi supernode as non-core supporting context
        MvcResult fullGraphResult = mockMvc.perform(get("/v1/clusters/{id}/graph", clusterId)
                        .param("maxNodes", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.truncated").value(false))
                .andReturn();

        JsonNode fullGraphNodes = objectMapper.readTree(fullGraphResult.getResponse().getContentAsString()).path("nodes");
        boolean foundCampusSupernodeContext = false;
        for (JsonNode n : fullGraphNodes) {
            if ("IP".equals(n.path("type").asText()) && n.path("supernode").asBoolean()) {
                foundCampusSupernodeContext = true;
                assertThat(n.path("in_core_cluster").asBoolean()).isFalse();
            }
        }
        assertThat(foundCampusSupernodeContext).isTrue();

        // Verify GET /v1/entities/{type}/{identifier}?raw=true for shared farm device and campus supernode IP
        mockMvc.perform(get("/v1/entities/DEVICE/{id}", "farm_dev_0").param("raw", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.containing_cluster_id").value(clusterId))
                .andExpect(jsonPath("$.entity.supernode").value(false))
                .andExpect(jsonPath("$.neighbors.length()").value(9)); // farm_acc_00, 03, 06, 09, 12, 15, 18, 21, 24

        mockMvc.perform(get("/v1/entities/IP/{id}", campusIp).param("raw", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entity.supernode").value(true))
                .andExpect(jsonPath("$.entity.degree").value(90)) // 65 campus + 25 farm accounts
                .andExpect(jsonPath("$.containing_cluster_id").isEmpty());

        // Verify GET /v1/graph/stats
        mockMvc.perform(get("/v1/graph/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account_count").value(155)) // 40 + 65 + 25 + 25
                .andExpect(jsonPath("$.cluster_count").value(1))
                .andExpect(jsonPath("$.supernode_count").value(1))
                .andExpect(jsonPath("$.duplicate_events").value(1));

        // Verify POST /v1/graph/rebuild 35 days later expires 30-day edges and dissolves stale cluster in memory + DB
        String rebuildBody = """
                {"reference_time": "2026-12-15T00:00:00Z"}
                """;
        mockMvc.perform(post("/v1/graph/rebuild")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rebuildBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active_cluster_count").value(0))
                .andExpect(jsonPath("$.cluster_changes[0].change_type").value("DISSOLVED"))
                .andExpect(jsonPath("$.cluster_changes[0].cluster_id").value(clusterId));

        ClusterRecordEntity dissolvedRecord = clusterRepository.findById(clusterId).orElseThrow();
        assertThat(dissolvedRecord.getStatus()).isEqualTo(ClusterStatus.DISSOLVED);
        assertThat(clusterMemberRepository.findByClusterId(clusterId)).isEmpty();
    }

    @Test
    void persistsGraphAndClustersRecoversFromColdStartAndRelaysClusterChangesToKafka() throws Exception {
        Instant t0 = Instant.parse("2026-11-06T15:00:00Z");

        // 1. Form Ring A (cl_000001: ringA_acc_1, ringA_acc_2 sharing dev_A)
        emit(new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                "evt_ringA_1",
                EventType.ACCOUNT_CREATED,
                t0,
                t0.plusSeconds(1),
                "ringA_acc_1",
                List.of(hashed(EntityType.DEVICE, "dev_A")),
                null, null, null, "cid-a1"
        ));
        emit(new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                "evt_ringA_2",
                EventType.PAYMENT_SUCCEEDED,
                t0.plusSeconds(10),
                t0.plusSeconds(11),
                "ringA_acc_2",
                List.of(hashed(EntityType.DEVICE, "dev_A")),
                new BigDecimal("500.00"), "INR", null, "cid-a2"
        ));

        // 2. Form Ring B (cl_000002: ringB_acc_1, ringB_acc_2 sharing dev_B)
        emit(new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                "evt_ringB_1",
                EventType.ACCOUNT_CREATED,
                t0.plusSeconds(20),
                t0.plusSeconds(21),
                "ringB_acc_1",
                List.of(hashed(EntityType.DEVICE, "dev_B")),
                null, null, null, "cid-b1"
        ));
        emit(new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                "evt_ringB_2",
                EventType.PAYMENT_SUCCEEDED,
                t0.plusSeconds(30),
                t0.plusSeconds(31),
                "ringB_acc_2",
                List.of(hashed(EntityType.DEVICE, "dev_B")),
                new BigDecimal("700.00"), "INR", null, "cid-b2"
        ));

        // 3. Bridge Ring A and Ring B via shared card_bridge -> MERGED into cl_000001
        emit(new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                "evt_bridge_1",
                EventType.PAYMENT_SUCCEEDED,
                t0.plusSeconds(40),
                t0.plusSeconds(41),
                "ringA_acc_2",
                List.of(hashed(EntityType.CARD, "card_bridge")),
                new BigDecimal("300.00"), "INR", null, "cid-br1"
        ));
        emit(new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                "evt_bridge_2",
                EventType.PAYMENT_SUCCEEDED,
                t0.plusSeconds(50),
                t0.plusSeconds(51),
                "ringB_acc_1",
                List.of(hashed(EntityType.CARD, "card_bridge")),
                new BigDecimal("300.00"), "INR", null, "cid-br2"
        ));

        // Verify PostgreSQL tables reflect the merged cluster and absorbed cluster
        assertThat(entityRepository.count()).isEqualTo(7L); // 4 accounts + 2 devices + 1 card
        assertThat(edgeRepository.count()).isEqualTo(6L);
        assertThat(accountActivityRepository.count()).isEqualTo(4L);

        ClusterRecordEntity activeMerged = clusterRepository.findById("cl_000001").orElseThrow();
        assertThat(activeMerged.getStatus()).isEqualTo(ClusterStatus.ACTIVE);
        assertThat(activeMerged.getAccountCount()).isEqualTo(4);
        assertThat(activeMerged.getSize()).isEqualTo(7);
        assertThat(clusterMemberRepository.findByClusterId("cl_000001")).hasSize(7);

        ClusterRecordEntity absorbed = clusterRepository.findById("cl_000002").orElseThrow();
        assertThat(absorbed.getStatus()).isEqualTo(ClusterStatus.MERGED);
        assertThat(clusterMemberRepository.findByClusterId("cl_000002")).isEmpty();

        // 4. Simulate cold-start restart: wipe in-memory state and hydrate from PostgreSQL via REST
        coordinatorService.clearInMemoryState();
        mockMvc.perform(get("/v1/graph/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.node_count").value(0))
                .andExpect(jsonPath("$.cluster_count").value(0));

        mockMvc.perform(post("/v1/graph/hydrate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.node_count").value(7))
                .andExpect(jsonPath("$.account_count").value(4))
                .andExpect(jsonPath("$.edge_count").value(6))
                .andExpect(jsonPath("$.cluster_count").value(1));

        // Verify hydrated cluster detail matches pre-crash topology and payment totals (500 + 700 + 300 + 300 = 1800)
        mockMvc.perform(get("/v1/clusters/cl_000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account_count").value(4))
                .andExpect(jsonPath("$.unique_device_count").value(2))
                .andExpect(jsonPath("$.unique_card_count").value(1))
                .andExpect(jsonPath("$.total_payments").value(4))
                .andExpect(jsonPath("$.total_payment_amount").value(1800.0));

        // 5. Emit a new event after cold-start hydration -> union-find seamlessly grows cl_000001 to 5 accounts
        emit(new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                "evt_post_hydrate",
                EventType.ACCOUNT_CREATED,
                t0.plusSeconds(60),
                t0.plusSeconds(61),
                "ringA_acc_3",
                List.of(hashed(EntityType.DEVICE, "dev_A")),
                null, null, null, "cid-post"
        ));

        mockMvc.perform(get("/v1/clusters/cl_000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account_count").value(5));

        // 6. Verify transactional outbox relay to rw.clusters.changed
        // (CREATED cl_1, CREATED cl_2, GREW cl_1 on card_bridge, MERGED cl_1 absorbing cl_2, GREW cl_1 post-hydrate)
        assertThat(outboxRelayService.countPending()).isEqualTo(5L);

        // Simulate transient Kafka failure -> 0 published, all 5 remain pending in order
        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Kafka broker temporarily unreachable"));
        when(graphKafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(failedFuture);

        assertThat(outboxRelayService.relayPendingChanges()).isZero();
        assertThat(outboxRelayService.countPending()).isEqualTo(5L);

        // Broker recovers -> all 5 ClusterChanged events publish in strict graphVersion order
        @SuppressWarnings("unchecked")
        SendResult<String, String> okResult = mock(SendResult.class);
        when(graphKafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(okResult));

        assertThat(outboxRelayService.relayPendingChanges()).isEqualTo(5);
        assertThat(outboxRelayService.countPending()).isZero();
        assertThat(outboxRelayService.countPublished()).isEqualTo(5L);

        ArgumentCaptor<String> topicCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        // 1 failed attempt + 5 successful sends = 6 total invocations
        verify(graphKafkaTemplate, times(6)).send(topicCaptor.capture(), keyCaptor.capture(), payloadCaptor.capture());

        List<String> payloads = payloadCaptor.getAllValues().subList(1, 6);
        ClusterChanged c0 = ContractsJson.mapper().readValue(payloads.get(0), ClusterChanged.class);
        ClusterChanged c1 = ContractsJson.mapper().readValue(payloads.get(1), ClusterChanged.class);
        ClusterChanged c2 = ContractsJson.mapper().readValue(payloads.get(2), ClusterChanged.class);
        ClusterChanged c3 = ContractsJson.mapper().readValue(payloads.get(3), ClusterChanged.class);
        ClusterChanged c4 = ContractsJson.mapper().readValue(payloads.get(4), ClusterChanged.class);

        assertThat(c0.changeType()).isEqualTo(ClusterChanged.ChangeType.CREATED);
        assertThat(c0.clusterId()).isEqualTo("cl_000001");
        assertThat(c1.changeType()).isEqualTo(ClusterChanged.ChangeType.CREATED);
        assertThat(c1.clusterId()).isEqualTo("cl_000002");
        assertThat(c2.changeType()).isEqualTo(ClusterChanged.ChangeType.GREW);
        assertThat(c2.clusterId()).isEqualTo("cl_000001");
        assertThat(c3.changeType()).isEqualTo(ClusterChanged.ChangeType.MERGED);
        assertThat(c3.clusterId()).isEqualTo("cl_000001");
        assertThat(c3.relatedClusterIds()).containsExactly("cl_000002");
        assertThat(c4.changeType()).isEqualTo(ClusterChanged.ChangeType.GREW);
        assertThat(c4.clusterId()).isEqualTo("cl_000001");
        assertThat(c4.accountCount()).isEqualTo(5);
    }

    @Test
    void structuredErrorsAndPoisonPayloadRejectionBehaveAsSpecified() throws Exception {
        mockMvc.perform(get("/v1/clusters/cl_missing")
                        .header("X-Correlation-Id", "cid-404"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Correlation-Id", "cid-404"))
                .andExpect(jsonPath("$.error_code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.correlation_id").value("cid-404"));

        mockMvc.perform(get("/v1/entities/UNKNOWN_TYPE/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("INVALID_ARGUMENT"));

        ConsumerRecord<String, String> poisonRecord = new ConsumerRecord<>(
                KafkaTopics.EVENTS_ACCEPTED, 0, 99L, "acc_bad", "{not-valid-json"
        );
        assertThatThrownBy(() -> eventConsumer.onAcceptedEvent(poisonRecord))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("offset=99");
    }

    private void emit(EventAccepted event) throws Exception {
        String json = ContractsJson.mapper().writeValueAsString(event);
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                KafkaTopics.EVENTS_ACCEPTED,
                0,
                offsetSeq.getAndIncrement(),
                event.accountId(),
                json
        );
        eventConsumer.onAcceptedEvent(record);
    }

    private HashedIdentifier hashed(EntityType type, String raw) {
        return new HashedIdentifier(type, hasher.hash(type, raw));
    }
}

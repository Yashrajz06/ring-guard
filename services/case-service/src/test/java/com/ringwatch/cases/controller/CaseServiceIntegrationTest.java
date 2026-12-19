package com.ringwatch.cases.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ringwatch.cases.repository.AlertRepository;
import com.ringwatch.cases.repository.AuditLogRepository;
import com.ringwatch.cases.repository.CaseDecisionRepository;
import com.ringwatch.cases.repository.CaseRepository;
import com.ringwatch.cases.repository.DecisionOutboxRepository;
import com.ringwatch.cases.repository.RefreshTokenRepository;
import com.ringwatch.cases.service.AlertsKafkaConsumer;
import com.ringwatch.cases.service.AuthService;
import com.ringwatch.cases.service.DecisionOutboxRelayService;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.Decision;
import com.ringwatch.contracts.event.AlertRaised;
import com.ringwatch.contracts.event.CaseDecisionMade;
import com.ringwatch.contracts.utils.ContractsJson;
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

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CaseServiceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private AlertsKafkaConsumer alertsConsumer;

    @Autowired
    private DecisionOutboxRelayService decisionOutboxRelayService;

    @Autowired
    private AlertRepository alertRepository;

    @Autowired
    private CaseRepository caseRepository;

    @Autowired
    private CaseDecisionRepository decisionRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private DecisionOutboxRepository decisionOutboxRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private KafkaTemplate<String, String> casesKafkaTemplate;

    private final AtomicLong offsetSeq = new AtomicLong(0L);

    @BeforeEach
    void resetState() {
        decisionOutboxRepository.deleteAll();
        decisionRepository.deleteAll();
        caseRepository.deleteAll();
        alertRepository.deleteAll();
        auditLogRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        authService.ensureDefaultAnalystsSeeded();
        reset(casesKafkaTemplate);
    }

    @Test
    void loginRefreshTokenRotationAndRbacEnforcementWorkEndToEnd() throws Exception {
        // 1. Unauthenticated request to /v1/alerts -> 401
        mockMvc.perform(get("/v1/alerts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("UNAUTHORIZED"));

        // 2. Login as ANALYST
        String analystLoginBody = """
                {"email": "analyst@ringwatch.io", "password": "RingWatch#2026"}
                """;
        MvcResult loginRes = mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(analystLoginBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyst.role").value("ANALYST"))
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String analystAccess = loginJson.path("access_token").asText();
        String analystRefresh = loginJson.path("refresh_token").asText();

        // 3. Rotate refresh token -> new token pair issued, old refresh token immediately revoked
        String refreshBody = """
                {"refresh_token": "%s"}
                """.formatted(analystRefresh);
        mockMvc.perform(post("/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andExpect(jsonPath("$.refresh_token").isNotEmpty());

        // Reusing rotated refresh token -> 401
        mockMvc.perform(post("/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody))
                .andExpect(status().isUnauthorized());

        // 4. ANALYST cannot access LEAD/ADMIN route /v1/ops/stats or /v1/audit -> 403 Forbidden
        mockMvc.perform(get("/v1/ops/stats")
                        .header("Authorization", "Bearer " + analystAccess))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error_code").value("FORBIDDEN"));

        // 5. LEAD can access /v1/ops/stats and /v1/audit -> 200 OK
        String leadAccess = loginAndGetAccessToken("lead@ringwatch.io");
        mockMvc.perform(get("/v1/ops/stats")
                        .header("Authorization", "Bearer " + leadAccess))
                .andExpect(status().isOk());

        mockMvc.perform(get("/v1/audit")
                        .header("Authorization", "Bearer " + leadAccess))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(3)); // 2 logins + 1 refresh
    }

    @Test
    void consumesAlertsPrioritizesQueueManagesCaseLifecycleAndRelaysDecisionsToKafka() throws Exception {
        String analystToken = loginAndGetAccessToken("analyst@ringwatch.io");
        String leadToken = loginAndGetAccessToken("lead@ringwatch.io");
        Instant t0 = Instant.parse("2026-11-06T18:00:00Z");

        // Emit two alerts: Medium (0.72) and Critical (0.94)
        emitAlert(new AlertRaised(
                AlertRaised.CURRENT_VERSION,
                "alt_evt_1",
                "cl_000010",
                0.72,
                0.65,
                8,
                List.of(new AlertRaised.Reason("SHARED_CARDS", "2 cards shared across 8 accounts", 0.35)),
                "evt_in_10",
                t0,
                t0.plusMillis(140)
        ));

        emitAlert(new AlertRaised(
                AlertRaised.CURRENT_VERSION,
                "alt_evt_2",
                "cl_000025",
                0.94,
                0.65,
                25,
                List.of(
                        new AlertRaised.Reason("SHARED_DEVICES", "25 accounts share 3 devices", 0.38),
                        new AlertRaised.Reason("CREATION_BURST", "25 of 25 accounts created within 60 minutes", 0.31)
                ),
                "evt_in_25",
                t0.plusSeconds(10),
                t0.plusSeconds(10).plusMillis(85)
        ));

        // Verify prioritized GET /v1/alerts: Critical (0.94) is ranked first
        MvcResult alertsRes = mockMvc.perform(get("/v1/alerts")
                        .header("Authorization", "Bearer " + analystToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(2))
                .andExpect(jsonPath("$.items[0].cluster_id").value("cl_000025"))
                .andExpect(jsonPath("$.items[0].priority").value("CRITICAL"))
                .andExpect(jsonPath("$.items[0].event_to_alert_latency_ms").value(85))
                .andExpect(jsonPath("$.items[1].cluster_id").value("cl_000010"))
                .andExpect(jsonPath("$.items[1].priority").value("MEDIUM"))
                .andReturn();

        JsonNode topAlert = objectMapper.readTree(alertsRes.getResponse().getContentAsString()).path("items").get(0);
        String criticalCaseId = topAlert.path("case_id").asText();

        // Filter by minScore=0.80 -> returns only the Critical alert
        mockMvc.perform(get("/v1/alerts")
                        .param("minScore", "0.80")
                        .header("Authorization", "Bearer " + analystToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(1));

        // ANALYST cannot assign case to another analyst (403), but LEAD can assign to analyst@ringwatch.io (200)
        mockMvc.perform(post("/v1/cases/{id}/assign", criticalCaseId)
                        .header("Authorization", "Bearer " + analystToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee_email\": \"other@ringwatch.io\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/v1/cases/{id}/assign", criticalCaseId)
                        .header("Authorization", "Bearer " + leadToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee_email\": \"analyst@ringwatch.io\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.assignee").value("analyst@ringwatch.io"));

        // ANALYST records CONFIRMED_FRAUD decision on criticalCaseId
        String decisionBody = """
                {
                  "decision": "CONFIRMED_FRAUD",
                  "note": "Verified coordinated 25-account farm sharing 3 emulator device fingerprints.",
                  "entity_ids": ["ACCOUNT:farm_acc_00", "DEVICE:dev_farm_hash_0"]
                }
                """;
        mockMvc.perform(post("/v1/cases/{id}/decision", criticalCaseId)
                        .header("Authorization", "Bearer " + analystToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED_CONFIRMED_FRAUD"))
                .andExpect(jsonPath("$.alert.status").value("CONFIRMED_FRAUD"))
                .andExpect(jsonPath("$.decisions.length()").value(1))
                .andExpect(jsonPath("$.decisions[0].decision").value("CONFIRMED_FRAUD"));

        // Relay decision outbox to Kafka topic rw.cases.decisions
        @SuppressWarnings("unchecked")
        SendResult<String, String> okResult = mock(SendResult.class);
        when(casesKafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(okResult));

        assertThat(decisionOutboxRelayService.relayPendingDecisions()).isEqualTo(1);

        ArgumentCaptor<String> topicCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(casesKafkaTemplate).send(topicCaptor.capture(), keyCaptor.capture(), payloadCaptor.capture());

        assertThat(topicCaptor.getValue()).isEqualTo(KafkaTopics.CASES_DECISIONS);
        assertThat(keyCaptor.getValue()).isEqualTo(criticalCaseId);

        CaseDecisionMade published = ContractsJson.mapper().readValue(payloadCaptor.getValue(), CaseDecisionMade.class);
        assertThat(published.caseId()).isEqualTo(criticalCaseId);
        assertThat(published.clusterId()).isEqualTo("cl_000025");
        assertThat(published.decision()).isEqualTo(Decision.CONFIRMED_FRAUD);
        assertThat(published.entityIds()).containsExactly("ACCOUNT:farm_acc_00", "DEVICE:dev_farm_hash_0");
        assertThat(published.reasonCodes()).containsExactly("SHARED_DEVICES", "CREATION_BURST");

        // Verify GET /v1/ops/stats
        mockMvc.perform(get("/v1/ops/stats")
                        .header("Authorization", "Bearer " + leadToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_alerts").value(2))
                .andExpect(jsonPath("$.confirmed_fraud_alerts").value(1))
                .andExpect(jsonPath("$.open_cases").value(1))
                .andExpect(jsonPath("$.closed_cases").value(1))
                .andExpect(jsonPath("$.published_decisions").value(1))
                .andExpect(jsonPath("$.p95_event_to_alert_latency_ms").value(140));
    }

    private String loginAndGetAccessToken(String email) throws Exception {
        String body = """
                {"email": "%s", "password": "RingWatch#2026"}
                """.formatted(email);
        MvcResult res = mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("access_token").asText();
    }

    private void emitAlert(AlertRaised event) throws Exception {
        String json = ContractsJson.mapper().writeValueAsString(event);
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                KafkaTopics.ALERTS_RAISED,
                0,
                offsetSeq.getAndIncrement(),
                event.clusterId(),
                json
        );
        alertsConsumer.onAlertRaised(record);
    }
}


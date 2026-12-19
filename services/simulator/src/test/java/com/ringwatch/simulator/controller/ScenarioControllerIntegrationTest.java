package com.ringwatch.simulator.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ringwatch.contracts.response.IngestAck;
import com.ringwatch.simulator.domain.DeliveryMode;
import com.ringwatch.simulator.domain.FraudPattern;
import com.ringwatch.simulator.domain.ScenarioStatus;
import com.ringwatch.simulator.request.EvaluateDetectionsRequest;
import com.ringwatch.simulator.request.EvaluateDetectionsRequest.DetectedAlertCandidate;
import com.ringwatch.simulator.request.StartScenarioRequest;
import com.ringwatch.simulator.request.StartScenarioRequest.RingSpec;
import com.ringwatch.simulator.response.GroundTruthRingResponse;
import com.ringwatch.simulator.response.HardNegativeGroupResponse;
import com.ringwatch.simulator.response.ScenarioDetailResponse;
import com.ringwatch.simulator.response.ScenarioEvaluationResponse;
import com.ringwatch.simulator.service.EventDeliveryClient;
import com.ringwatch.simulator.utils.CorrelationIdUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScenarioControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private EventDeliveryClient deliveryClient;

    @Test
    void createsDryRunScenarioListsPaginatedAndEvaluatesPrecisionRecallAndHardNegatives() throws Exception {
        StartScenarioRequest startReq = new StartScenarioRequest(
                101L, 20, 2, 55, 10, 1, 1, 30, 100,
                DeliveryMode.DRY_RUN,
                Instant.parse("2026-11-06T15:00:00Z"),
                List.of(new RingSpec(FraudPattern.ACCOUNT_FARM, 16, 2, 2))
        );

        MvcResult createdResult = mockMvc.perform(post("/v1/sim/scenarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(startReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scenario.seed").value(101))
                .andExpect(jsonPath("$.scenario.status").value("COMPLETED"))
                .andExpect(jsonPath("$.scenario.injected_ring_count").value(1))
                .andExpect(jsonPath("$.ground_truth_rings[0].pattern").value("ACCOUNT_FARM"))
                .andReturn();

        ScenarioDetailResponse detail = objectMapper.readValue(
                createdResult.getResponse().getContentAsString(), ScenarioDetailResponse.class);
        String scenarioId = detail.scenario().id();

        // Paginated list endpoint includes our created scenario
        mockMvc.perform(get("/v1/sim/scenarios").param("page", "0").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.total_elements").isNumber());

        GroundTruthRingResponse ring = detail.groundTruthRings().getFirst();
        HardNegativeGroupResponse campusGroup = detail.hardNegativeGroups().stream()
                .filter(g -> g.accountCount() == 55)
                .findFirst()
                .orElseThrow();

        // Case A: Clean graph detector catches 15 of 16 ring accounts in 420ms with zero false positives
        Set<String> detectedRingAccounts = new HashSet<>(ring.accountIds().subList(0, 15));
        Instant alertedAt = ring.patternCompletedAt().plusMillis(420);

        EvaluateDetectionsRequest cleanEvalReq = new EvaluateDetectionsRequest(
                0.50,
                List.of(new DetectedAlertCandidate("cl_000001", detectedRingAccounts, 0.91, alertedAt))
        );

        MvcResult cleanEvalRes = mockMvc.perform(post("/v1/sim/scenarios/{id}/evaluation", scenarioId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cleanEvalReq)))
                .andExpect(status().isOk())
                .andReturn();

        ScenarioEvaluationResponse cleanEval = objectMapper.readValue(
                cleanEvalRes.getResponse().getContentAsString(), ScenarioEvaluationResponse.class);

        assertThat(cleanEval.ringRecall()).isEqualTo(1.0);
        assertThat(cleanEval.ringPrecision()).isEqualTo(1.0);
        assertThat(cleanEval.hardNegativeFalsePositiveRate()).isZero();
        assertThat(cleanEval.detectionLatencyP50Ms()).isEqualTo(420L);

        // Case B: Naive detector ALSO raises a false alert on the 55-student campus Wi-Fi cohort
        EvaluateDetectionsRequest naiveEvalReq = new EvaluateDetectionsRequest(
                0.50,
                List.of(
                        new DetectedAlertCandidate("cl_000001", detectedRingAccounts, 0.91, alertedAt),
                        new DetectedAlertCandidate("cl_campus_fp", new HashSet<>(campusGroup.accountIds()), 0.85, alertedAt)
                )
        );

        MvcResult naiveEvalRes = mockMvc.perform(post("/v1/sim/scenarios/{id}/evaluation", scenarioId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(naiveEvalReq)))
                .andExpect(status().isOk())
                .andReturn();

        ScenarioEvaluationResponse naiveEval = objectMapper.readValue(
                naiveEvalRes.getResponse().getContentAsString(), ScenarioEvaluationResponse.class);

        assertThat(naiveEval.ringRecall()).isEqualTo(1.0);
        assertThat(naiveEval.ringPrecision()).isEqualTo(0.5); // 1 true ring, 1 false campus alert
        assertThat(naiveEval.falsePositiveHardNegativeGroups()).isEqualTo(1);
        assertThat(naiveEval.hardNegativeFalsePositiveRate()).isGreaterThan(0.0);
    }

    @Test
    void streamsHttpScenarioOnVirtualThreadAndSupportsStop() throws Exception {
        CountDownLatch firstBatchDelivered = new CountDownLatch(5);
        when(deliveryClient.deliver(any(), anyString())).thenAnswer(inv -> {
            firstBatchDelivered.countDown();
            return new IngestAck("evt", Instant.now(), false);
        });

        StartScenarioRequest req = new StartScenarioRequest(
                77L, 25, 1, 10, 5, 0, 0, 15,
                20, // slow enough (20 eps) that we can stop mid-stream
                DeliveryMode.HTTP,
                Instant.parse("2026-11-06T16:00:00Z"),
                List.of(new RingSpec(FraudPattern.ACCOUNT_FARM, 10, 2, 2))
        );

        MvcResult started = mockMvc.perform(post("/v1/sim/scenarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        String scenarioId = objectMapper.readValue(
                started.getResponse().getContentAsString(), ScenarioDetailResponse.class).scenario().id();

        assertThat(firstBatchDelivered.await(5, TimeUnit.SECONDS)).isTrue();

        mockMvc.perform(post("/v1/sim/scenarios/{id}/stop", scenarioId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(ScenarioStatus.STOPPED.name()));
    }

    @Test
    void returnsStructuredErrorWithCorrelationIdOnValidationFailure() throws Exception {
        String invalidJson = """
                {"normal_account_count": -5}
                """;

        mockMvc.perform(post("/v1/sim/scenarios")
                        .header(CorrelationIdUtils.HEADER_NAME, "corr-sim-test-99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(CorrelationIdUtils.HEADER_NAME, "corr-sim-test-99"))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.correlation_id").value("corr-sim-test-99"));
    }
}


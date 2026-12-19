package com.ringwatch.gateway.controller;

import com.ringwatch.contracts.domain.AnalystRole;
import com.ringwatch.contracts.utils.JwtTokenUtils;
import com.ringwatch.gateway.domain.DownstreamService;
import com.ringwatch.gateway.utils.RouteMatcherUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GatewayIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenUtils jwtTokenUtils;

    @Test
    void routeMatcherDirectsEveryEndpointToCorrectDownstreamService() {
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/events"))
                .contains(DownstreamService.INGESTION);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/clusters/cl_000001"))
                .contains(DownstreamService.GRAPH_BUILDER);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/clusters/cl_000001/graph"))
                .contains(DownstreamService.GRAPH_BUILDER);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/clusters/cl_000001/explanation"))
                .contains(DownstreamService.RISK_SCORING);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/entities/DEVICE/abc/risk"))
                .contains(DownstreamService.RISK_SCORING);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/entities/DEVICE/abc"))
                .contains(DownstreamService.GRAPH_BUILDER);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/alerts"))
                .contains(DownstreamService.CASE_SERVICE);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/cases/case_000001/decision"))
                .contains(DownstreamService.CASE_SERVICE);
        assertThat(RouteMatcherUtils.resolveTargetService("/v1/sim/scenarios"))
                .contains(DownstreamService.SIMULATOR);
    }

    @Test
    void enforcesJwtRbacCorsAndServesGatewayStats() throws Exception {
        // 1. CORS preflight OPTIONS -> 204 with Access-Control-Allow-Origin
        mockMvc.perform(options("/v1/alerts")
                        .header("Origin", "http://localhost:3000"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));

        // 2. Protected route without Bearer token -> 401
        mockMvc.perform(get("/v1/alerts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("UNAUTHORIZED"));

        // 3. ANALYST token attempting ADMIN route POST /v1/sim/scenarios -> 403 Forbidden
        String analystToken = jwtTokenUtils.issueAccessToken(
                "usr_1", "analyst@ringwatch.io", AnalystRole.ANALYST, Instant.now(), 900);
        mockMvc.perform(post("/v1/sim/scenarios")
                        .header("Authorization", "Bearer " + analystToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error_code").value("FORBIDDEN"));

        // 4. Gateway stats endpoint accessible with valid token
        mockMvc.perform(get("/v1/gateway/stats")
                        .header("Authorization", "Bearer " + analystToken)
                        .header("X-Correlation-Id", "cid-gw-stats"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "cid-gw-stats"))
                .andExpect(jsonPath("$.unauthorized_requests").value(1))
                .andExpect(jsonPath("$.service_routes.GRAPH_BUILDER").value("http://localhost:8082"));
    }
}


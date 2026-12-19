package com.ringwatch.scoring.controller;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.scoring.request.TriggerClusterScoreRequest;
import com.ringwatch.scoring.response.ClusterExplanationResponse;
import com.ringwatch.scoring.response.ClusterExplanationResponse.ScoreHistoryPoint;
import com.ringwatch.scoring.response.EntityRiskResponse;
import com.ringwatch.scoring.response.PageResponse;
import com.ringwatch.scoring.response.PatternWeightResponse;
import com.ringwatch.scoring.response.ScoringStatsResponse;
import com.ringwatch.scoring.service.RiskScoringService;
import com.ringwatch.scoring.utils.CorrelationIdUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Versioned REST API for cluster explanations, score history, entity risk, and scoring stats (spec §10).
 */
@RestController
@RequestMapping("/v1")
public class RiskScoringController {

    private final RiskScoringService scoringService;

    public RiskScoringController(RiskScoringService scoringService) {
        this.scoringService = scoringService;
    }

    @GetMapping("/clusters/{id}/explanation")
    public ResponseEntity<ClusterExplanationResponse> getClusterExplanation(
            @PathVariable("id") String clusterId,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(scoringService.getClusterExplanation(clusterId));
    }

    @GetMapping("/clusters/{id}/scores")
    public ResponseEntity<PageResponse<ScoreHistoryPoint>> getClusterScoreHistory(
            @PathVariable("id") String clusterId,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(scoringService.getClusterScoreHistory(clusterId, page, size));
    }

    @PostMapping("/clusters/{id}/score")
    public ResponseEntity<ClusterExplanationResponse> triggerClusterScore(
            @PathVariable("id") String clusterId,
            @RequestBody(required = false) TriggerClusterScoreRequest body,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        String triggerEventId = body != null ? body.triggeringEventId() : null;
        Instant triggerReceivedAt = body != null ? body.triggeringEventReceivedAt() : null;
        boolean forceAlert = body != null && Boolean.TRUE.equals(body.forceAlert());
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(scoringService.scoreCluster(clusterId, triggerEventId, triggerReceivedAt, forceAlert));
    }

    @GetMapping("/entities/{type}/{identifier}/risk")
    public ResponseEntity<EntityRiskResponse> getEntityRisk(
            @PathVariable("type") String rawType,
            @PathVariable("identifier") String identifier,
            @RequestParam(name = "raw", defaultValue = "false") boolean raw,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        EntityType entityType = parseEntityType(rawType);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(scoringService.getEntityRisk(entityType, identifier, raw));
    }

    @GetMapping("/scoring/weights")
    public ResponseEntity<List<PatternWeightResponse>> listPatternWeights(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(scoringService.listPatternWeights());
    }

    @GetMapping("/scoring/stats")
    public ResponseEntity<ScoringStatsResponse> getStats(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(scoringService.getStats());
    }

    private static EntityType parseEntityType(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            throw new IllegalArgumentException("Entity type must not be blank");
        }
        try {
            return EntityType.valueOf(rawType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported entity type: " + rawType);
        }
    }
}


package com.ringwatch.scoring.service;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.event.CaseDecisionMade;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.scoring.response.ClusterExplanationResponse;
import com.ringwatch.scoring.response.ClusterExplanationResponse.ScoreHistoryPoint;
import com.ringwatch.scoring.response.EntityRiskResponse;
import com.ringwatch.scoring.response.PageResponse;
import com.ringwatch.scoring.response.PatternWeightResponse;
import com.ringwatch.scoring.response.ScoringStatsResponse;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RiskScoringService {

    Optional<ClusterExplanationResponse> handleClusterChanged(ClusterChanged event);

    void handleCaseDecision(CaseDecisionMade decision);

    ClusterExplanationResponse scoreCluster(
            String clusterId,
            String triggeringEventId,
            Instant triggeringEventReceivedAt,
            boolean forceAlert
    );

    ClusterExplanationResponse getClusterExplanation(String clusterId);

    PageResponse<ScoreHistoryPoint> getClusterScoreHistory(String clusterId, int page, int size);

    EntityRiskResponse getEntityRisk(EntityType type, String identifier, boolean raw);

    List<PatternWeightResponse> listPatternWeights();

    ScoringStatsResponse getStats();
}


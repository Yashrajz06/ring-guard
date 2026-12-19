package com.ringwatch.cases.service;

import com.ringwatch.cases.domain.AlertStatus;
import com.ringwatch.cases.domain.CaseStatus;
import com.ringwatch.cases.request.AssignCaseRequest;
import com.ringwatch.cases.request.CaseDecisionRequest;
import com.ringwatch.cases.response.AlertResponse;
import com.ringwatch.cases.response.AuditLogResponse;
import com.ringwatch.cases.response.CaseResponse;
import com.ringwatch.cases.response.OpsStatsResponse;
import com.ringwatch.cases.response.PageResponse;
import com.ringwatch.contracts.event.AlertRaised;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;

import java.util.Optional;

public interface CaseWorkflowService {

    Optional<AlertResponse> ingestAlertRaised(AlertRaised event);

    PageResponse<AlertResponse> listAlerts(AlertStatus status, Double minScore, int page, int size);

    AlertResponse getAlert(String alertId);

    PageResponse<CaseResponse> listCases(CaseStatus status, String assignee, int page, int size);

    CaseResponse getCase(String caseId);

    CaseResponse assignCase(String caseId, AssignCaseRequest request, TokenClaims actor);

    CaseResponse recordDecision(String caseId, CaseDecisionRequest request, TokenClaims actor);

    PageResponse<AuditLogResponse> listAuditLogs(int page, int size);

    OpsStatsResponse getOpsStats();
}


package com.ringwatch.cases.controller;

import com.ringwatch.cases.domain.AlertStatus;
import com.ringwatch.cases.domain.CaseStatus;
import com.ringwatch.cases.request.AssignCaseRequest;
import com.ringwatch.cases.request.CaseDecisionRequest;
import com.ringwatch.cases.response.AlertResponse;
import com.ringwatch.cases.response.AuditLogResponse;
import com.ringwatch.cases.response.CaseResponse;
import com.ringwatch.cases.response.OpsStatsResponse;
import com.ringwatch.cases.response.PageResponse;
import com.ringwatch.cases.service.CaseWorkflowService;
import com.ringwatch.cases.utils.AuthenticatedAnalystContext;
import com.ringwatch.cases.utils.CorrelationIdUtils;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Versioned REST endpoints for prioritized alerts, case workflow, analyst decisions,
 * append-only audit log, and operational stats (spec §10).
 */
@RestController
@RequestMapping("/v1")
public class CaseWorkflowController {

    private final CaseWorkflowService workflowService;

    public CaseWorkflowController(CaseWorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @GetMapping("/alerts")
    public ResponseEntity<PageResponse<AlertResponse>> listAlerts(
            @RequestParam(name = "status", required = false) AlertStatus status,
            @RequestParam(name = "minScore", required = false) Double minScore,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.listAlerts(status, minScore, page, size));
    }

    @GetMapping("/alerts/{id}")
    public ResponseEntity<AlertResponse> getAlert(
            @PathVariable("id") String alertId,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.getAlert(alertId));
    }

    @GetMapping("/cases")
    public ResponseEntity<PageResponse<CaseResponse>> listCases(
            @RequestParam(name = "status", required = false) CaseStatus status,
            @RequestParam(name = "assignee", required = false) String assignee,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.listCases(status, assignee, page, size));
    }

    @GetMapping("/cases/{id}")
    public ResponseEntity<CaseResponse> getCase(
            @PathVariable("id") String caseId,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.getCase(caseId));
    }

    @PostMapping("/cases/{id}/assign")
    public ResponseEntity<CaseResponse> assignCase(
            @PathVariable("id") String caseId,
            @Valid @RequestBody AssignCaseRequest body,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        TokenClaims actor = AuthenticatedAnalystContext.require(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.assignCase(caseId, body, actor));
    }

    @PostMapping("/cases/{id}/decision")
    public ResponseEntity<CaseResponse> recordDecision(
            @PathVariable("id") String caseId,
            @Valid @RequestBody CaseDecisionRequest body,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        TokenClaims actor = AuthenticatedAnalystContext.require(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.recordDecision(caseId, body, actor));
    }

    @GetMapping("/audit")
    public ResponseEntity<PageResponse<AuditLogResponse>> listAuditLogs(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "50") int size,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.listAuditLogs(page, size));
    }

    @GetMapping("/ops/stats")
    public ResponseEntity<OpsStatsResponse> getOpsStats(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(workflowService.getOpsStats());
    }
}


package com.ringwatch.cases.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.ringwatch.cases.config.CaseServiceProperties;
import com.ringwatch.cases.domain.AlertPriority;
import com.ringwatch.cases.domain.AlertStatus;
import com.ringwatch.cases.domain.CaseStatus;
import com.ringwatch.cases.exception.ForbiddenException;
import com.ringwatch.cases.exception.ResourceNotFoundException;
import com.ringwatch.cases.model.AlertEntity;
import com.ringwatch.cases.model.AuditLogEntity;
import com.ringwatch.cases.model.CaseDecisionEntity;
import com.ringwatch.cases.model.CaseEntity;
import com.ringwatch.cases.model.DecisionOutboxEntity;
import com.ringwatch.cases.repository.AlertRepository;
import com.ringwatch.cases.repository.AuditLogRepository;
import com.ringwatch.cases.repository.CaseDecisionRepository;
import com.ringwatch.cases.repository.CaseRepository;
import com.ringwatch.cases.repository.DecisionOutboxRepository;
import com.ringwatch.cases.request.AssignCaseRequest;
import com.ringwatch.cases.request.CaseDecisionRequest;
import com.ringwatch.cases.response.AlertResponse;
import com.ringwatch.cases.response.AuditLogResponse;
import com.ringwatch.cases.response.CaseDecisionResponse;
import com.ringwatch.cases.response.CaseResponse;
import com.ringwatch.cases.response.OpsStatsResponse;
import com.ringwatch.cases.response.PageResponse;
import com.ringwatch.cases.service.CaseWorkflowService;
import com.ringwatch.cases.service.DecisionOutboxRelayService;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.AnalystRole;
import com.ringwatch.contracts.domain.Decision;
import com.ringwatch.contracts.event.AlertRaised;
import com.ringwatch.contracts.event.CaseDecisionMade;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class CaseWorkflowServiceImpl implements CaseWorkflowService {

    private static final Logger log = LoggerFactory.getLogger(CaseWorkflowServiceImpl.class);

    private static final TypeReference<List<AlertRaised.Reason>> REASONS_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final AlertRepository alertRepository;
    private final CaseRepository caseRepository;
    private final CaseDecisionRepository decisionRepository;
    private final AuditLogRepository auditLogRepository;
    private final DecisionOutboxRepository decisionOutboxRepository;
    private final DecisionOutboxRelayService decisionOutboxRelayService;
    private final CaseServiceProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public CaseWorkflowServiceImpl(
            AlertRepository alertRepository,
            CaseRepository caseRepository,
            CaseDecisionRepository decisionRepository,
            AuditLogRepository auditLogRepository,
            DecisionOutboxRepository decisionOutboxRepository,
            DecisionOutboxRelayService decisionOutboxRelayService,
            CaseServiceProperties properties,
            TransactionTemplate transactionTemplate,
            Clock clock
    ) {
        this.alertRepository = alertRepository;
        this.caseRepository = caseRepository;
        this.decisionRepository = decisionRepository;
        this.auditLogRepository = auditLogRepository;
        this.decisionOutboxRepository = decisionOutboxRepository;
        this.decisionOutboxRelayService = decisionOutboxRelayService;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Override
    public Optional<AlertResponse> ingestAlertRaised(AlertRaised event) {
        Objects.requireNonNull(event, "event");
        if (alertRepository.findByEventId(event.eventId()).isPresent()) {
            log.debug("Duplicate AlertRaised eventId={} ignored", event.eventId());
            return Optional.empty();
        }

        AlertEntity savedAlert = transactionTemplate.execute(status -> {
            Instant now = event.scoredAt() != null ? event.scoredAt() : clock.instant();
            Optional<AlertEntity> existingOpen = alertRepository
                    .findFirstByClusterIdAndStatusInOrderByCreatedAtDesc(
                            event.clusterId(),
                            List.of(AlertStatus.OPEN, AlertStatus.IN_REVIEW, AlertStatus.NEEDS_INFO)
                    );

            if (existingOpen.isPresent()) {
                AlertEntity alert = existingOpen.get();
                alert.setScore(event.score());
                alert.setPriority(AlertPriority.fromScore(event.score()));
                alert.setAccountCount(event.accountCount());
                alert.setTopReasonsJson(writeJson(event.topReasons()));
                alert.setUpdatedAt(now);
                return alertRepository.save(alert);
            }

            long seq = alertRepository.count() + 1L;
            String alertId = String.format("alt_%06d", seq);
            String caseId = String.format("case_%06d", seq);
            Long latencyMs = null;
            if (event.triggeringEventReceivedAt() != null && now.isAfter(event.triggeringEventReceivedAt())) {
                latencyMs = Duration.between(event.triggeringEventReceivedAt(), now).toMillis();
            }

            AlertEntity alert = new AlertEntity(
                    alertId,
                    event.eventId(),
                    event.clusterId(),
                    event.score(),
                    event.threshold(),
                    event.accountCount(),
                    AlertPriority.fromScore(event.score()),
                    AlertStatus.OPEN,
                    writeJson(event.topReasons()),
                    event.triggeringEventId(),
                    event.triggeringEventReceivedAt(),
                    latencyMs,
                    now,
                    now
            );
            alertRepository.save(alert);

            CaseEntity caseEntity = new CaseEntity(
                    caseId,
                    alertId,
                    event.clusterId(),
                    null,
                    CaseStatus.OPEN,
                    now,
                    now,
                    null
            );
            caseRepository.save(caseEntity);

            appendAudit(
                    "system:risk-scoring",
                    AnalystRole.ADMIN,
                    "ALERT_AND_CASE_CREATED",
                    caseId,
                    Map.of(
                            "alertId", alertId,
                            "clusterId", event.clusterId(),
                            "score", event.score(),
                            "priority", alert.getPriority().name()
                    ),
                    now
            );
            return alert;
        });

        return Optional.of(toAlertResponse(savedAlert));
    }

    @Override
    public PageResponse<AlertResponse> listAlerts(AlertStatus status, Double minScore, int page, int size) {
        double threshold = minScore != null ? minScore : 0.0;
        List<AlertResponse> filtered = alertRepository.findAllByOrderByScoreDescCreatedAtDesc().stream()
                .filter(a -> status == null || a.getStatus() == status)
                .filter(a -> a.getScore() >= threshold)
                .map(this::toAlertResponse)
                .toList();
        return PageResponse.of(filtered, page, size);
    }

    @Override
    public AlertResponse getAlert(String alertId) {
        AlertEntity alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + alertId));
        return toAlertResponse(alert);
    }

    @Override
    public PageResponse<CaseResponse> listCases(CaseStatus status, String assignee, int page, int size) {
        List<CaseResponse> filtered = caseRepository.findAllByOrderByOpenedAtDesc().stream()
                .filter(c -> status == null || c.getStatus() == status)
                .filter(c -> assignee == null || assignee.isBlank()
                        || (c.getAssignee() != null && c.getAssignee().equalsIgnoreCase(assignee.trim())))
                .map(this::toCaseResponse)
                .toList();
        return PageResponse.of(filtered, page, size);
    }

    @Override
    public CaseResponse getCase(String caseId) {
        CaseEntity caseEntity = caseRepository.findById(caseId)
                .orElseThrow(() -> new ResourceNotFoundException("Case not found: " + caseId));
        return toCaseResponse(caseEntity);
    }

    @Override
    public CaseResponse assignCase(String caseId, AssignCaseRequest request, TokenClaims actor) {
        String targetAssignee = request.assigneeEmail().trim();
        if (!actor.role().hasPrivilegeOf(AnalystRole.LEAD)
                && !targetAssignee.equalsIgnoreCase(actor.email())) {
            throw new ForbiddenException("ANALYST role may only self-assign cases; LEAD or ADMIN required to assign others");
        }

        CaseEntity updated = transactionTemplate.execute(status -> {
            CaseEntity caseEntity = caseRepository.findById(caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Case not found: " + caseId));
            AlertEntity alert = alertRepository.findById(caseEntity.getAlertId())
                    .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + caseEntity.getAlertId()));

            Instant now = clock.instant();
            caseEntity.setAssignee(targetAssignee);
            if (caseEntity.getStatus() == CaseStatus.OPEN) {
                caseEntity.setStatus(CaseStatus.IN_REVIEW);
            }
            caseEntity.setUpdatedAt(now);
            caseRepository.save(caseEntity);

            if (alert.getStatus() == AlertStatus.OPEN) {
                alert.setStatus(AlertStatus.IN_REVIEW);
                alert.setUpdatedAt(now);
                alertRepository.save(alert);
            }

            appendAudit(
                    actor.email(),
                    actor.role(),
                    "CASE_ASSIGNED",
                    caseId,
                    Map.of("assignee", targetAssignee, "clusterId", caseEntity.getClusterId()),
                    now
            );
            return caseEntity;
        });

        return toCaseResponse(updated);
    }

    @Override
    public CaseResponse recordDecision(String caseId, CaseDecisionRequest request, TokenClaims actor) {
        CaseEntity updated = transactionTemplate.execute(status -> {
            CaseEntity caseEntity = caseRepository.findById(caseId)
                    .orElseThrow(() -> new ResourceNotFoundException("Case not found: " + caseId));
            AlertEntity alert = alertRepository.findById(caseEntity.getAlertId())
                    .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + caseEntity.getAlertId()));

            Instant now = clock.instant();
            List<String> entityIds = request.entityIds() != null ? List.copyOf(request.entityIds()) : List.of();
            List<String> reasonCodes = resolveReasonCodes(request.reasonCodes(), alert);

            switch (request.decision()) {
                case CONFIRMED_FRAUD -> {
                    caseEntity.setStatus(CaseStatus.CLOSED_CONFIRMED_FRAUD);
                    caseEntity.setClosedAt(now);
                    alert.setStatus(AlertStatus.CONFIRMED_FRAUD);
                }
                case DISMISSED -> {
                    caseEntity.setStatus(CaseStatus.CLOSED_DISMISSED);
                    caseEntity.setClosedAt(now);
                    alert.setStatus(AlertStatus.DISMISSED);
                }
                case NEEDS_INFO -> {
                    caseEntity.setStatus(CaseStatus.NEEDS_INFO);
                    alert.setStatus(AlertStatus.NEEDS_INFO);
                }
            }
            if (caseEntity.getAssignee() == null) {
                caseEntity.setAssignee(actor.email());
            }
            caseEntity.setUpdatedAt(now);
            alert.setUpdatedAt(now);
            caseRepository.save(caseEntity);
            alertRepository.save(alert);

            String decisionId = "dec_" + UUID.randomUUID().toString().substring(0, 8);
            CaseDecisionEntity decisionEntity = new CaseDecisionEntity(
                    decisionId,
                    caseId,
                    alert.getId(),
                    caseEntity.getClusterId(),
                    actor.subject(),
                    actor.email(),
                    request.decision(),
                    request.note(),
                    writeJson(entityIds),
                    writeJson(reasonCodes),
                    now
            );
            decisionRepository.save(decisionEntity);

            CaseDecisionMade eventPayload = new CaseDecisionMade(
                    CaseDecisionMade.CURRENT_VERSION,
                    decisionId,
                    caseId,
                    alert.getId(),
                    caseEntity.getClusterId(),
                    request.decision(),
                    actor.subject(),
                    entityIds,
                    reasonCodes,
                    now
            );
            DecisionOutboxEntity outbox = new DecisionOutboxEntity(
                    decisionId,
                    caseId,
                    caseEntity.getClusterId(),
                    KafkaTopics.CASES_DECISIONS,
                    writeJson(eventPayload),
                    now
            );
            decisionOutboxRepository.save(outbox);

            Map<String, Object> auditDetails = new LinkedHashMap<>();
            auditDetails.put("decisionId", decisionId);
            auditDetails.put("decision", request.decision().name());
            auditDetails.put("clusterId", caseEntity.getClusterId());
            auditDetails.put("note", request.note() != null ? request.note() : "");
            auditDetails.put("entityIds", entityIds);
            auditDetails.put("reasonCodes", reasonCodes);

            appendAudit(
                    actor.email(),
                    actor.role(),
                    "CASE_DECISION_" + request.decision().name(),
                    caseId,
                    auditDetails,
                    now
            );

            return caseEntity;
        });

        if (Boolean.TRUE.equals(properties.outboxRelayEnabled())) {
            decisionOutboxRelayService.relayPendingDecisions();
        }

        return toCaseResponse(updated);
    }

    @Override
    public PageResponse<AuditLogResponse> listAuditLogs(int page, int size) {
        List<AuditLogResponse> all = auditLogRepository.findAllByOrderByAtDescIdDesc().stream()
                .map(a -> new AuditLogResponse(
                        a.getId(),
                        a.getActor(),
                        a.getActorRole(),
                        a.getAction(),
                        a.getTarget(),
                        readJson(a.getDetailsJson(), MAP_TYPE),
                        a.getAt()
                ))
                .toList();
        return PageResponse.of(all, page, size);
    }

    @Override
    public OpsStatsResponse getOpsStats() {
        List<AlertEntity> allAlerts = alertRepository.findAll();
        List<Long> latencies = allAlerts.stream()
                .map(AlertEntity::getEventToAlertLatencyMs)
                .filter(Objects::nonNull)
                .sorted()
                .toList();

        double avgLatency = latencies.isEmpty()
                ? 0.0
                : latencies.stream().mapToLong(Long::longValue).average().orElse(0.0);
        long p95Latency = 0L;
        if (!latencies.isEmpty()) {
            int idx = Math.min(latencies.size() - 1, (int) Math.ceil(0.95 * latencies.size()) - 1);
            p95Latency = latencies.get(Math.max(0, idx));
        }

        long openCases = caseRepository.countByStatus(CaseStatus.OPEN)
                + caseRepository.countByStatus(CaseStatus.IN_REVIEW)
                + caseRepository.countByStatus(CaseStatus.NEEDS_INFO);
        long closedCases = caseRepository.countByStatus(CaseStatus.CLOSED_CONFIRMED_FRAUD)
                + caseRepository.countByStatus(CaseStatus.CLOSED_DISMISSED);

        return new OpsStatsResponse(
                allAlerts.size(),
                alertRepository.countByStatus(AlertStatus.OPEN),
                alertRepository.countByStatus(AlertStatus.IN_REVIEW),
                alertRepository.countByStatus(AlertStatus.CONFIRMED_FRAUD),
                alertRepository.countByStatus(AlertStatus.DISMISSED),
                openCases,
                closedCases,
                decisionRepository.count(),
                auditLogRepository.count(),
                decisionOutboxRepository.countByPublishedAtIsNull(),
                decisionOutboxRepository.countByPublishedAtIsNotNull(),
                Math.round(avgLatency * 100.0) / 100.0,
                p95Latency,
                clock.instant()
        );
    }

    private List<String> resolveReasonCodes(List<String> requestedCodes, AlertEntity alert) {
        if (requestedCodes != null && !requestedCodes.isEmpty()) {
            return List.copyOf(requestedCodes);
        }
        List<AlertRaised.Reason> topReasons = readJson(alert.getTopReasonsJson(), REASONS_TYPE);
        return topReasons.stream()
                .map(AlertRaised.Reason::code)
                .toList();
    }

    private AlertResponse toAlertResponse(AlertEntity alert) {
        String caseId = caseRepository.findByAlertId(alert.getId())
                .map(CaseEntity::getId)
                .orElse(null);
        List<AlertRaised.Reason> reasons = readJson(alert.getTopReasonsJson(), REASONS_TYPE);
        return new AlertResponse(
                alert.getId(),
                caseId,
                alert.getClusterId(),
                alert.getScore(),
                alert.getThreshold(),
                alert.getAccountCount(),
                alert.getPriority(),
                alert.getStatus(),
                reasons,
                alert.getTriggeringEventId(),
                alert.getTriggeringEventReceivedAt(),
                alert.getEventToAlertLatencyMs(),
                alert.getCreatedAt(),
                alert.getUpdatedAt()
        );
    }

    private CaseResponse toCaseResponse(CaseEntity c) {
        AlertEntity alert = alertRepository.findById(c.getAlertId()).orElse(null);
        AlertResponse alertResponse = alert != null ? toAlertResponse(alert) : null;
        List<CaseDecisionResponse> decisions = decisionRepository.findByCaseIdOrderByDecidedAtDesc(c.getId()).stream()
                .map(d -> new CaseDecisionResponse(
                        d.getId(),
                        d.getCaseId(),
                        d.getAlertId(),
                        d.getClusterId(),
                        d.getAnalystId(),
                        d.getAnalystEmail(),
                        d.getDecision(),
                        d.getNote(),
                        readJson(d.getEntityIdsJson(), STRING_LIST_TYPE),
                        readJson(d.getReasonCodesJson(), STRING_LIST_TYPE),
                        d.getDecidedAt()
                ))
                .toList();

        return new CaseResponse(
                c.getId(),
                c.getAlertId(),
                c.getClusterId(),
                c.getAssignee(),
                c.getStatus(),
                alertResponse,
                decisions,
                c.getOpenedAt(),
                c.getUpdatedAt(),
                c.getClosedAt()
        );
    }

    private void appendAudit(
            String actor,
            AnalystRole role,
            String action,
            String target,
            Map<String, Object> details,
            Instant now
    ) {
        auditLogRepository.save(new AuditLogEntity(actor, role, action, target, writeJson(details), now));
    }

    private static String writeJson(Object value) {
        try {
            return ContractsJson.mapper().writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private static <T> T readJson(String json, TypeReference<T> typeRef) {
        try {
            return ContractsJson.mapper().readValue(json, typeRef);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize JSON", ex);
        }
    }
}


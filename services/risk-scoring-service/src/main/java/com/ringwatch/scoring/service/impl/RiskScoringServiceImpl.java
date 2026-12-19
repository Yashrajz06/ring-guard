package com.ringwatch.scoring.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.Decision;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.event.AlertRaised;
import com.ringwatch.contracts.event.CaseDecisionMade;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.response.PropagationResult;
import com.ringwatch.graphcore.service.RiskPropagator;
import com.ringwatch.scoring.config.RiskScoringProperties;
import com.ringwatch.scoring.domain.FeatureCode;
import com.ringwatch.scoring.exception.ResourceNotFoundException;
import com.ringwatch.scoring.model.AlertOutboxEntity;
import com.ringwatch.scoring.model.ClusterScoreEntity;
import com.ringwatch.scoring.model.EntityRiskEntity;
import com.ringwatch.scoring.model.PatternWeightEntity;
import com.ringwatch.scoring.model.ProcessedScoringEventEntity;
import com.ringwatch.scoring.repository.AlertOutboxRepository;
import com.ringwatch.scoring.repository.ClusterScoreRepository;
import com.ringwatch.scoring.repository.EntityRiskRepository;
import com.ringwatch.scoring.repository.PatternWeightRepository;
import com.ringwatch.scoring.repository.ProcessedScoringEventRepository;
import com.ringwatch.scoring.response.ClusterExplanationResponse;
import com.ringwatch.scoring.response.ClusterExplanationResponse.RankedReasonItem;
import com.ringwatch.scoring.response.ClusterExplanationResponse.ScoreHistoryPoint;
import com.ringwatch.scoring.response.EntityRiskResponse;
import com.ringwatch.scoring.response.GraphClusterDetailPayload;
import com.ringwatch.scoring.response.GraphSubgraphPayload;
import com.ringwatch.scoring.response.PageResponse;
import com.ringwatch.scoring.response.PatternWeightResponse;
import com.ringwatch.scoring.response.ScoringStatsResponse;
import com.ringwatch.scoring.service.AlertOutboxRelayService;
import com.ringwatch.scoring.service.GraphBuilderClient;
import com.ringwatch.scoring.service.RiskScoringService;
import com.ringwatch.scoring.utils.FeatureExtractor;
import com.ringwatch.scoring.utils.SubgraphViewAdapter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class RiskScoringServiceImpl implements RiskScoringService {

    private static final Logger log = LoggerFactory.getLogger(RiskScoringServiceImpl.class);

    private static final TypeReference<Map<String, Double>> FEATURES_MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<RankedReasonItem>> REASONS_LIST_TYPE = new TypeReference<>() {};

    private final ClusterScoreRepository clusterScoreRepository;
    private final EntityRiskRepository entityRiskRepository;
    private final PatternWeightRepository patternWeightRepository;
    private final ProcessedScoringEventRepository processedEventRepository;
    private final AlertOutboxRepository alertOutboxRepository;
    private final GraphBuilderClient graphBuilderClient;
    private final AlertOutboxRelayService alertOutboxRelayService;
    private final RiskPropagator riskPropagator;
    private final IdentifierHasher identifierHasher;
    private final RiskScoringProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    private final AtomicLong totalScoresComputed = new AtomicLong();
    private final AtomicLong totalAlertsRaised = new AtomicLong();
    private final AtomicLong totalDecisionsProcessed = new AtomicLong();

    private final Counter scoresComputedCounter;
    private final Counter alertsRaisedCounter;
    private final Counter decisionsProcessedCounter;

    public RiskScoringServiceImpl(
            ClusterScoreRepository clusterScoreRepository,
            EntityRiskRepository entityRiskRepository,
            PatternWeightRepository patternWeightRepository,
            ProcessedScoringEventRepository processedEventRepository,
            AlertOutboxRepository alertOutboxRepository,
            GraphBuilderClient graphBuilderClient,
            AlertOutboxRelayService alertOutboxRelayService,
            RiskPropagator riskPropagator,
            IdentifierHasher identifierHasher,
            RiskScoringProperties properties,
            TransactionTemplate transactionTemplate,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.clusterScoreRepository = clusterScoreRepository;
        this.entityRiskRepository = entityRiskRepository;
        this.patternWeightRepository = patternWeightRepository;
        this.processedEventRepository = processedEventRepository;
        this.alertOutboxRepository = alertOutboxRepository;
        this.graphBuilderClient = graphBuilderClient;
        this.alertOutboxRelayService = alertOutboxRelayService;
        this.riskPropagator = riskPropagator;
        this.identifierHasher = identifierHasher;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;

        this.scoresComputedCounter = Counter.builder("ringwatch.scoring.clusters.scored").register(meterRegistry);
        this.alertsRaisedCounter = Counter.builder("ringwatch.scoring.alerts.raised").register(meterRegistry);
        this.decisionsProcessedCounter = Counter.builder("ringwatch.scoring.decisions.processed").register(meterRegistry);
    }

    @Override
    public Optional<ClusterExplanationResponse> handleClusterChanged(ClusterChanged event) {
        Objects.requireNonNull(event, "event");
        if (processedEventRepository.existsById(event.eventId())) {
            log.debug("Duplicate ClusterChanged eventId={} ignored", event.eventId());
            return Optional.empty();
        }

        if (event.changeType() == ClusterChanged.ChangeType.DISSOLVED) {
            recordProcessedEvent(event.eventId(), KafkaTopics.CLUSTERS_CHANGED);
            return Optional.empty();
        }

        Optional<ClusterScoreEntity> latestOpt =
                clusterScoreRepository.findFirstByClusterIdOrderByComputedAtDescIdDesc(event.clusterId());
        if (latestOpt.isPresent() && event.graphVersion() < latestOpt.get().getGraphVersion()) {
            log.info(
                    "Dropping stale ClusterChanged eventId={} clusterId={} eventGraphVersion={} < latestScoredVersion={}",
                    event.eventId(),
                    event.clusterId(),
                    event.graphVersion(),
                    latestOpt.get().getGraphVersion()
            );
            recordProcessedEvent(event.eventId(), KafkaTopics.CLUSTERS_CHANGED);
            return Optional.empty();
        }

        Optional<GraphClusterDetailPayload> detailOpt = graphBuilderClient.fetchClusterDetail(event.clusterId());
        if (detailOpt.isEmpty()) {
            recordProcessedEvent(event.eventId(), KafkaTopics.CLUSTERS_CHANGED);
            return Optional.empty();
        }
        Optional<GraphSubgraphPayload> subgraphOpt =
                graphBuilderClient.fetchClusterSubgraph(event.clusterId(), 250);

        ClusterExplanationResponse explanation = computeAndPersistScore(
                detailOpt.get(),
                subgraphOpt.orElse(null),
                event.triggeringEventId(),
                event.triggeringEventReceivedAt(),
                false,
                event.eventId()
        );
        return Optional.of(explanation);
    }

    @Override
    public ClusterExplanationResponse scoreCluster(
            String clusterId,
            String triggeringEventId,
            Instant triggeringEventReceivedAt,
            boolean forceAlert
    ) {
        GraphClusterDetailPayload detail = graphBuilderClient.fetchClusterDetail(clusterId)
                .orElseThrow(() -> new ResourceNotFoundException("Cluster not found in Graph Builder: " + clusterId));
        GraphSubgraphPayload subgraph = graphBuilderClient.fetchClusterSubgraph(clusterId, 250)
                .orElse(null);

        return computeAndPersistScore(
                detail,
                subgraph,
                triggeringEventId,
                triggeringEventReceivedAt,
                forceAlert,
                null
        );
    }

    @Override
    public void handleCaseDecision(CaseDecisionMade decision) {
        Objects.requireNonNull(decision, "decision");
        if (processedEventRepository.existsById(decision.eventId())) {
            log.debug("Duplicate CaseDecisionMade eventId={} ignored", decision.eventId());
            return;
        }

        GraphSubgraphPayload subgraph = decision.clusterId() != null
                ? graphBuilderClient.fetchClusterSubgraph(decision.clusterId(), 500).orElse(null)
                : null;

        transactionTemplate.executeWithoutResult(status -> {
            ensurePatternWeightsInitialized();
            Instant now = decision.decidedAt() != null ? decision.decidedAt() : clock.instant();

            if (decision.decision() == Decision.CONFIRMED_FRAUD) {
                applyConfirmedFraudPropagation(decision, subgraph, now);
            } else if (decision.decision() == Decision.DISMISSED) {
                applyDismissalWeightAdjustment(decision, now);
            }

            processedEventRepository.save(new ProcessedScoringEventEntity(
                    decision.eventId(),
                    KafkaTopics.CASES_DECISIONS,
                    now
            ));
        });

        totalDecisionsProcessed.incrementAndGet();
        decisionsProcessedCounter.increment();

        // Re-score the affected cluster if it is still active in Graph Builder so score history updates immediately
        if (decision.clusterId() != null) {
            graphBuilderClient.fetchClusterDetail(decision.clusterId()).ifPresent(detail -> {
                boolean forceAlert = decision.decision() == Decision.CONFIRMED_FRAUD;
                computeAndPersistScore(detail, subgraph, decision.eventId(), decision.decidedAt(), forceAlert, null);
            });
        }
    }

    @Override
    public ClusterExplanationResponse getClusterExplanation(String clusterId) {
        Optional<ClusterScoreEntity> latestOpt =
                clusterScoreRepository.findFirstByClusterIdOrderByComputedAtDescIdDesc(clusterId);
        if (latestOpt.isEmpty()) {
            return scoreCluster(clusterId, null, null, false);
        }
        return toExplanationResponse(latestOpt.get());
    }

    @Override
    public PageResponse<ScoreHistoryPoint> getClusterScoreHistory(String clusterId, int page, int size) {
        List<ClusterScoreEntity> rows = clusterScoreRepository.findByClusterIdOrderByComputedAtDescIdDesc(clusterId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("No score history found for cluster: " + clusterId);
        }
        List<ScoreHistoryPoint> points = rows.stream()
                .map(r -> new ScoreHistoryPoint(
                        r.getId(),
                        r.getGraphVersion(),
                        r.getScore(),
                        r.isAlertRaised(),
                        r.getAccountCount(),
                        r.getComputedAt()
                ))
                .toList();
        return PageResponse.of(points, page, size);
    }

    @Override
    public EntityRiskResponse getEntityRisk(EntityType type, String identifier, boolean raw) {
        Objects.requireNonNull(type, "type");
        if (identifier == null || identifier.isBlank()) {
            throw new IllegalArgumentException("identifier must not be blank");
        }
        String resolvedValue = (type == EntityType.ACCOUNT || !raw)
                ? identifier.trim()
                : identifierHasher.hash(type, identifier);
        EntityId entityId = EntityId.of(type, resolvedValue);

        return entityRiskRepository.findById(entityId.canonical())
                .map(r -> new EntityRiskResponse(
                        r.getEntityId(),
                        r.getEntityType(),
                        r.getRisk(),
                        r.getSource(),
                        r.getHopDepth(),
                        r.getUpdatedAt()
                ))
                .orElseGet(() -> new EntityRiskResponse(
                        entityId.canonical(),
                        type,
                        0.0,
                        "NONE",
                        0,
                        clock.instant()
                ));
    }

    @Override
    public List<PatternWeightResponse> listPatternWeights() {
        transactionTemplate.executeWithoutResult(status -> ensurePatternWeightsInitialized());
        return patternWeightRepository.findAllByOrderByReasonCodeAsc().stream()
                .map(this::toPatternWeightResponse)
                .toList();
    }

    @Override
    public ScoringStatsResponse getStats() {
        return new ScoringStatsResponse(
                totalScoresComputed.get(),
                totalAlertsRaised.get(),
                totalDecisionsProcessed.get(),
                entityRiskRepository.count(),
                alertOutboxRepository.countByPublishedAtIsNull(),
                alertOutboxRepository.countByPublishedAtIsNotNull(),
                clock.instant()
        );
    }

    private ClusterExplanationResponse computeAndPersistScore(
            GraphClusterDetailPayload detail,
            GraphSubgraphPayload subgraph,
            String triggeringEventId,
            Instant triggeringEventReceivedAt,
            boolean forceAlert,
            String clusterChangedEventIdToMark
    ) {
        record SavedScoreOutcome(ClusterScoreEntity savedScore, boolean raisedAlert) {}

        SavedScoreOutcome outcome = transactionTemplate.execute(status -> {
            ensurePatternWeightsInitialized();

            Set<String> candidateEntityIds = new LinkedHashSet<>();
            if (detail.accountIds() != null) {
                for (String acc : detail.accountIds()) {
                    candidateEntityIds.add(EntityId.account(acc).canonical());
                }
            }
            if (detail.members() != null) {
                for (GraphClusterDetailPayload.ClusterMemberItem m : detail.members()) {
                    candidateEntityIds.add(m.id());
                }
            }
            if (subgraph != null && subgraph.nodes() != null) {
                for (GraphSubgraphPayload.SubgraphNode n : subgraph.nodes()) {
                    candidateEntityIds.add(n.id());
                }
            }

            Map<String, Double> neighborRisks = new HashMap<>();
            if (!candidateEntityIds.isEmpty()) {
                for (EntityRiskEntity riskRow : entityRiskRepository.findByEntityIdIn(candidateEntityIds)) {
                    neighborRisks.put(riskRow.getEntityId(), riskRow.getRisk());
                }
            }

            Map<FeatureCode, PatternWeightResponse> activeWeights = loadActiveWeightsMap();
            FeatureExtractor.ComputedClusterScore computed = FeatureExtractor.compute(
                    detail,
                    neighborRisks,
                    activeWeights,
                    properties
            );

            Optional<ClusterScoreEntity> lastAlertOpt = clusterScoreRepository
                    .findFirstByClusterIdAndAlertRaisedTrueOrderByComputedAtDescIdDesc(detail.clusterId());

            boolean crossesThreshold = computed.score() >= properties.alertThreshold();
            boolean passesCooldown = forceAlert
                    || lastAlertOpt.isEmpty()
                    || computed.score() >= lastAlertOpt.get().getScore() + properties.alertCooldownDelta();
            boolean shouldRaiseAlert = crossesThreshold && passesCooldown;

            Instant now = clock.instant();
            String featuresJson = writeJson(computed.features());
            String explanationJson = writeJson(computed.rankedReasons());

            ClusterScoreEntity scoreEntity = new ClusterScoreEntity(
                    detail.clusterId(),
                    detail.graphVersion(),
                    computed.score(),
                    properties.alertThreshold(),
                    shouldRaiseAlert,
                    detail.accountCount(),
                    featuresJson,
                    explanationJson,
                    triggeringEventId,
                    triggeringEventReceivedAt,
                    now
            );
            scoreEntity = clusterScoreRepository.save(scoreEntity);

            if (shouldRaiseAlert) {
                List<AlertRaised.Reason> topReasons = computed.rankedReasons().stream()
                        .filter(r -> r.contribution() > 0.0)
                        .limit(4)
                        .map(r -> new AlertRaised.Reason(r.code(), r.description(), r.contribution()))
                        .toList();

                String alertEventId = "alt_" + detail.clusterId() + "_v" + detail.graphVersion() + "_" + scoreEntity.getId();
                AlertRaised alertPayload = new AlertRaised(
                        AlertRaised.CURRENT_VERSION,
                        alertEventId,
                        detail.clusterId(),
                        computed.score(),
                        properties.alertThreshold(),
                        detail.accountCount(),
                        topReasons,
                        triggeringEventId,
                        triggeringEventReceivedAt,
                        now
                );

                AlertOutboxEntity outbox = new AlertOutboxEntity(
                        alertEventId,
                        detail.clusterId(),
                        computed.score(),
                        KafkaTopics.ALERTS_RAISED,
                        writeJson(alertPayload),
                        now
                );
                alertOutboxRepository.save(outbox);

                String topSummary = topReasons.isEmpty() ? "none" : topReasons.getFirst().description();
                log.info(
                        "[RINGWATCH-ALERT] clusterId={} score={} threshold={} accounts={} topReason=\"{}\"",
                        detail.clusterId(),
                        computed.score(),
                        properties.alertThreshold(),
                        detail.accountCount(),
                        topSummary
                );
            }

            if (clusterChangedEventIdToMark != null) {
                processedEventRepository.save(new ProcessedScoringEventEntity(
                        clusterChangedEventIdToMark,
                        KafkaTopics.CLUSTERS_CHANGED,
                        now
                ));
            }

            return new SavedScoreOutcome(scoreEntity, shouldRaiseAlert);
        });

        totalScoresComputed.incrementAndGet();
        scoresComputedCounter.increment();

        if (outcome.raisedAlert()) {
            totalAlertsRaised.incrementAndGet();
            alertsRaisedCounter.increment();
            if (Boolean.TRUE.equals(properties.outboxRelayEnabled())) {
                alertOutboxRelayService.relayPendingAlerts();
            }
        }

        return toExplanationResponse(outcome.savedScore());
    }

    private void applyConfirmedFraudPropagation(
            CaseDecisionMade decision,
            GraphSubgraphPayload subgraph,
            Instant now
    ) {
        Set<EntityId> seeds = new LinkedHashSet<>();
        for (String rawId : decision.entityIds()) {
            if (rawId != null && !rawId.isBlank()) {
                seeds.add(parseEntityId(rawId.trim()));
            }
        }
        if (seeds.isEmpty() && subgraph != null && subgraph.nodes() != null) {
            for (GraphSubgraphPayload.SubgraphNode n : subgraph.nodes()) {
                if (n.inCoreCluster() && n.type() == EntityType.ACCOUNT) {
                    seeds.add(EntityId.parse(n.id()));
                }
            }
        }

        SubgraphViewAdapter graphView = SubgraphViewAdapter.fromSubgraph(subgraph, seeds);

        Set<String> allKnownEntityKeys = new LinkedHashSet<>();
        for (EntityId s : seeds) {
            allKnownEntityKeys.add(s.canonical());
        }
        if (subgraph != null && subgraph.nodes() != null) {
            for (GraphSubgraphPayload.SubgraphNode n : subgraph.nodes()) {
                allKnownEntityKeys.add(n.id());
            }
        }

        Map<EntityId, Double> existingRisks = new HashMap<>();
        if (!allKnownEntityKeys.isEmpty()) {
            for (EntityRiskEntity row : entityRiskRepository.findByEntityIdIn(allKnownEntityKeys)) {
                existingRisks.put(EntityId.parse(row.getEntityId()), row.getRisk());
            }
        }

        PropagationResult result = riskPropagator.propagate(graphView, seeds, existingRisks);
        for (Map.Entry<EntityId, Double> entry : result.increasedRisks().entrySet()) {
            EntityId id = entry.getKey();
            double newRisk = Math.round(entry.getValue() * 10_000.0) / 10_000.0;
            boolean isSeed = seeds.contains(id);
            String source = (isSeed ? "CONFIRMED_FRAUD:" : "PROPAGATED_FROM:") + decision.caseId();
            int hopDepth = isSeed ? 0 : 1;

            EntityRiskEntity rec = entityRiskRepository.findById(id.canonical()).orElse(null);
            if (rec == null) {
                rec = new EntityRiskEntity(id.canonical(), id.type(), newRisk, source, hopDepth, now);
            } else {
                rec.setRisk(newRisk);
                rec.setSource(source);
                rec.setHopDepth(hopDepth);
                rec.setUpdatedAt(now);
            }
            entityRiskRepository.save(rec);
        }

        log.info(
                "[RINGWATCH-FEEDBACK] decision=CONFIRMED_FRAUD caseId={} clusterId={} seeds={} entitiesIncreased={}",
                decision.caseId(),
                decision.clusterId(),
                seeds.size(),
                result.increasedRisks().size()
        );
    }

    private void applyDismissalWeightAdjustment(CaseDecisionMade decision, Instant now) {
        List<String> targetCodes = new ArrayList<>(decision.reasonCodes());
        if (targetCodes.isEmpty() && decision.clusterId() != null) {
            clusterScoreRepository.findFirstByClusterIdOrderByComputedAtDescIdDesc(decision.clusterId())
                    .ifPresent(latest -> {
                        List<RankedReasonItem> reasons = readJson(latest.getExplanationJson(), REASONS_LIST_TYPE);
                        reasons.stream()
                                .filter(r -> r.contribution() > 0.0)
                                .limit(2)
                                .map(RankedReasonItem::code)
                                .forEach(targetCodes::add);
                    });
        }

        for (String code : targetCodes) {
            String normalizedCode = code.trim().toUpperCase(Locale.ROOT);
            patternWeightRepository.findById(normalizedCode).ifPresent(weightEntity -> {
                double decayed = weightEntity.getMultiplier() * properties.dismissalDecayFactor();
                double bounded = Math.max(properties.minPatternMultiplier(), Math.round(decayed * 10_000.0) / 10_000.0);
                weightEntity.setMultiplier(bounded);
                weightEntity.setDismissalCount(weightEntity.getDismissalCount() + 1L);
                weightEntity.setUpdatedAt(now);
                patternWeightRepository.save(weightEntity);
                log.info(
                        "[RINGWATCH-FEEDBACK] decision=DISMISSED caseId={} reasonCode={} newMultiplier={} dismissals={}",
                        decision.caseId(),
                        normalizedCode,
                        bounded,
                        weightEntity.getDismissalCount()
                );
            });
        }
    }

    private void ensurePatternWeightsInitialized() {
        Instant now = clock.instant();
        for (FeatureCode code : FeatureCode.values()) {
            if (!patternWeightRepository.existsById(code.name())) {
                patternWeightRepository.save(new PatternWeightEntity(
                        code.name(),
                        properties.weights().forFeature(code),
                        1.0,
                        0L,
                        now
                ));
            }
        }
    }

    private Map<FeatureCode, PatternWeightResponse> loadActiveWeightsMap() {
        Map<FeatureCode, PatternWeightResponse> map = new EnumMap<>(FeatureCode.class);
        for (PatternWeightEntity entity : patternWeightRepository.findAll()) {
            try {
                FeatureCode code = FeatureCode.valueOf(entity.getReasonCode());
                map.put(code, toPatternWeightResponse(entity));
            } catch (IllegalArgumentException ignored) {
                // Ignore custom/legacy codes
            }
        }
        return map;
    }

    private PatternWeightResponse toPatternWeightResponse(PatternWeightEntity entity) {
        String metricKey = entity.getReasonCode().toLowerCase(Locale.ROOT);
        try {
            metricKey = FeatureCode.valueOf(entity.getReasonCode()).metricKey();
        } catch (IllegalArgumentException ignored) {
        }
        double effective = Math.round(entity.getBaseWeight() * entity.getMultiplier() * 10_000.0) / 10_000.0;
        return new PatternWeightResponse(
                entity.getReasonCode(),
                metricKey,
                entity.getBaseWeight(),
                entity.getMultiplier(),
                effective,
                entity.getDismissalCount(),
                entity.getUpdatedAt()
        );
    }

    private ClusterExplanationResponse toExplanationResponse(ClusterScoreEntity latest) {
        Map<String, Double> features = readJson(latest.getFeaturesJson(), FEATURES_MAP_TYPE);
        List<RankedReasonItem> reasons = readJson(latest.getExplanationJson(), REASONS_LIST_TYPE);
        List<ScoreHistoryPoint> history = clusterScoreRepository
                .findByClusterIdOrderByComputedAtAscIdAsc(latest.getClusterId())
                .stream()
                .map(r -> new ScoreHistoryPoint(
                        r.getId(),
                        r.getGraphVersion(),
                        r.getScore(),
                        r.isAlertRaised(),
                        r.getAccountCount(),
                        r.getComputedAt()
                ))
                .toList();

        return new ClusterExplanationResponse(
                latest.getClusterId(),
                latest.getGraphVersion(),
                latest.getScore(),
                latest.getThreshold(),
                latest.isAlertRaised(),
                latest.getAccountCount(),
                features,
                reasons,
                history,
                latest.getTriggeringEventId(),
                latest.getTriggeringEventReceivedAt(),
                latest.getComputedAt()
        );
    }

    private void recordProcessedEvent(String eventId, String topic) {
        transactionTemplate.executeWithoutResult(status -> {
            if (!processedEventRepository.existsById(eventId)) {
                processedEventRepository.save(new ProcessedScoringEventEntity(eventId, topic, clock.instant()));
            }
        });
    }

    private static EntityId parseEntityId(String raw) {
        if (raw.contains(":")) {
            return EntityId.parse(raw);
        }
        return EntityId.account(raw);
    }

    private static String writeJson(Object value) {
        try {
            return ContractsJson.mapper().writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize scoring JSON", ex);
        }
    }

    private static <T> T readJson(String json, TypeReference<T> typeRef) {
        try {
            return ContractsJson.mapper().readValue(json, typeRef);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize scoring JSON", ex);
        }
    }
}


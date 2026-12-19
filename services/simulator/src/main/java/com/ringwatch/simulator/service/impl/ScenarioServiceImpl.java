package com.ringwatch.simulator.service.impl;

import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.simulator.config.SimulatorProperties;
import com.ringwatch.simulator.domain.DeliveryMode;
import com.ringwatch.simulator.domain.ScenarioStatus;
import com.ringwatch.simulator.exception.ResourceNotFoundException;
import com.ringwatch.simulator.model.GroundTruthHardNegativeEntity;
import com.ringwatch.simulator.model.GroundTruthRingEntity;
import com.ringwatch.simulator.model.ScenarioEntity;
import com.ringwatch.simulator.repository.GroundTruthHardNegativeRepository;
import com.ringwatch.simulator.repository.GroundTruthRingRepository;
import com.ringwatch.simulator.repository.ScenarioRepository;
import com.ringwatch.simulator.request.EvaluateDetectionsRequest;
import com.ringwatch.simulator.request.EvaluateDetectionsRequest.DetectedAlertCandidate;
import com.ringwatch.simulator.request.StartScenarioRequest;
import com.ringwatch.simulator.response.GroundTruthRingResponse;
import com.ringwatch.simulator.response.HardNegativeGroupResponse;
import com.ringwatch.simulator.response.PageResponse;
import com.ringwatch.simulator.response.ScenarioDetailResponse;
import com.ringwatch.simulator.response.ScenarioEvaluationResponse;
import com.ringwatch.simulator.response.ScenarioEvaluationResponse.RingMatchSummary;
import com.ringwatch.simulator.response.ScenarioResponse;
import com.ringwatch.simulator.service.EventDeliveryClient;
import com.ringwatch.simulator.service.ScenarioService;
import com.ringwatch.simulator.service.TrafficGenerator;
import com.ringwatch.simulator.service.TrafficGenerator.GeneratedHardNegative;
import com.ringwatch.simulator.service.TrafficGenerator.GeneratedRing;
import com.ringwatch.simulator.service.TrafficGenerator.GeneratedScenarioPlan;
import com.ringwatch.simulator.utils.ScenarioMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ScenarioServiceImpl implements ScenarioService {

    private static final Logger log = LoggerFactory.getLogger(ScenarioServiceImpl.class);
    private static final int PROGRESS_FLUSH_BATCH = 25;
    private static final int MAX_CONSECUTIVE_HTTP_FAILURES = 10;

    private final ScenarioRepository scenarioRepository;
    private final GroundTruthRingRepository ringRepository;
    private final GroundTruthHardNegativeRepository hardNegativeRepository;
    private final TrafficGenerator trafficGenerator;
    private final EventDeliveryClient deliveryClient;
    private final SimulatorProperties properties;
    private final ExecutorService scenarioExecutor;
    private final TransactionTemplate txTemplate;
    private final Clock clock;

    private final Map<String, AtomicBoolean> stopFlags = new ConcurrentHashMap<>();

    public ScenarioServiceImpl(
            ScenarioRepository scenarioRepository,
            GroundTruthRingRepository ringRepository,
            GroundTruthHardNegativeRepository hardNegativeRepository,
            TrafficGenerator trafficGenerator,
            EventDeliveryClient deliveryClient,
            SimulatorProperties properties,
            ExecutorService scenarioExecutor,
            TransactionTemplate txTemplate,
            Clock clock
    ) {
        this.scenarioRepository = scenarioRepository;
        this.ringRepository = ringRepository;
        this.hardNegativeRepository = hardNegativeRepository;
        this.trafficGenerator = trafficGenerator;
        this.deliveryClient = deliveryClient;
        this.properties = properties;
        this.scenarioExecutor = scenarioExecutor;
        this.txTemplate = txTemplate;
        this.clock = clock;
    }

    @Override
    public ScenarioDetailResponse startScenario(StartScenarioRequest rawRequest) {
        StartScenarioRequest request = rawRequest != null
                ? rawRequest
                : new StartScenarioRequest(null, null, null, null, null, null, null, null, null, null, null, null);

        long seed = request.seed() != null ? request.seed() : ThreadLocalRandom.current().nextLong(1, 1_000_000L);
        int eps = request.eventsPerSecond() != null
                ? request.eventsPerSecond()
                : properties.defaultEventsPerSecond();
        DeliveryMode mode = request.resolvedDeliveryMode();
        Instant now = clock.instant();
        String scenarioId = "scen_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);

        GeneratedScenarioPlan plan = trafficGenerator.generatePlan(scenarioId, seed, request, now);

        ScenarioDetailResponse persisted = txTemplate.execute(status -> {
            ScenarioStatus initialStatus = mode == DeliveryMode.DRY_RUN
                    ? ScenarioStatus.COMPLETED
                    : ScenarioStatus.RUNNING;

            ScenarioEntity entity = new ScenarioEntity(
                    scenarioId,
                    seed,
                    initialStatus,
                    mode,
                    eps,
                    plan.events().size(),
                    ScenarioMapper.toJson(request),
                    now
            );
            if (mode == DeliveryMode.DRY_RUN) {
                entity.setEventsEmitted(plan.events().size());
                entity.setFinishedAt(now);
            }
            scenarioRepository.save(entity);

            List<GroundTruthRingEntity> ringEntities = new ArrayList<>(plan.rings().size());
            for (GeneratedRing r : plan.rings()) {
                ringEntities.add(new GroundTruthRingEntity(
                        scenarioId,
                        r.ringId(),
                        r.pattern(),
                        r.accountIds().size(),
                        ScenarioMapper.toJson(r.accountIds()),
                        ScenarioMapper.toJson(r.sharedIdentifiers()),
                        r.completionEventId(),
                        r.injectedAt(),
                        r.patternCompletedAt()
                ));
            }
            ringRepository.saveAll(ringEntities);

            List<GroundTruthHardNegativeEntity> hnEntities = new ArrayList<>(plan.hardNegatives().size());
            for (GeneratedHardNegative hn : plan.hardNegatives()) {
                hnEntities.add(new GroundTruthHardNegativeEntity(
                        scenarioId,
                        hn.groupId(),
                        hn.negativeType(),
                        hn.accountIds().size(),
                        ScenarioMapper.toJson(hn.accountIds()),
                        ScenarioMapper.toJson(hn.sharedIdentifiers()),
                        hn.createdAt()
                ));
            }
            hardNegativeRepository.saveAll(hnEntities);

            return new ScenarioDetailResponse(
                    ScenarioMapper.toScenarioResponse(entity, ringEntities.size(), hnEntities.size()),
                    request,
                    ringEntities.stream().map(ScenarioMapper::toRingResponse).toList(),
                    hnEntities.stream().map(ScenarioMapper::toHardNegativeResponse).toList()
            );
        });

        if (mode == DeliveryMode.HTTP) {
            AtomicBoolean stopFlag = new AtomicBoolean(false);
            stopFlags.put(scenarioId, stopFlag);
            scenarioExecutor.submit(() -> emitEventsAsync(scenarioId, plan.events(), eps, stopFlag));
        }

        log.info("Started scenario id={} seed={} mode={} events={} rings={} hardNegatives={}",
                scenarioId, seed, mode, plan.events().size(), plan.rings().size(), plan.hardNegatives().size());

        return persisted;
    }

    private void emitEventsAsync(
            String scenarioId,
            List<IngestEventRequest> events,
            int eventsPerSecond,
            AtomicBoolean stopFlag
    ) {
        int emitted = 0;
        int failed = 0;
        int consecutiveFailures = 0;
        String failureReason = null;
        long intervalNanos = eventsPerSecond > 0 ? 1_000_000_000L / eventsPerSecond : 0L;
        long nextTickNanos = System.nanoTime();

        try {
            for (IngestEventRequest event : events) {
                if (stopFlag.get() || Thread.currentThread().isInterrupted()) {
                    break;
                }

                if (intervalNanos > 0) {
                    long waitNanos = nextTickNanos - System.nanoTime();
                    if (waitNanos > 0) {
                        Thread.sleep(Duration.ofNanos(waitNanos));
                    }
                    nextTickNanos += intervalNanos;
                }

                try {
                    deliveryClient.deliver(event, scenarioId + ":" + event.eventId());
                    emitted++;
                    consecutiveFailures = 0;
                } catch (Exception ex) {
                    failed++;
                    consecutiveFailures++;
                    failureReason = ex.getMessage();
                    if (consecutiveFailures >= MAX_CONSECUTIVE_HTTP_FAILURES) {
                        log.warn("Aborting scenario {} after {} consecutive HTTP failures: {}",
                                scenarioId, consecutiveFailures, failureReason);
                        flushScenarioProgress(scenarioId, emitted, failed, ScenarioStatus.FAILED, failureReason);
                        return;
                    }
                }

                if ((emitted + failed) % PROGRESS_FLUSH_BATCH == 0) {
                    flushScenarioProgress(scenarioId, emitted, failed, null, null);
                }
            }

            ScenarioStatus terminal = stopFlag.get() ? ScenarioStatus.STOPPED : ScenarioStatus.COMPLETED;
            flushScenarioProgress(scenarioId, emitted, failed, terminal, failureReason);
            log.info("Finished scenario id={} status={} emitted={} failed={}", scenarioId, terminal, emitted, failed);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            flushScenarioProgress(scenarioId, emitted, failed, ScenarioStatus.STOPPED, "Interrupted");
        } finally {
            stopFlags.remove(scenarioId);
        }
    }

    private void flushScenarioProgress(
            String scenarioId,
            int emitted,
            int failed,
            ScenarioStatus terminalStatus,
            String errorMessage
    ) {
        txTemplate.executeWithoutResult(status -> scenarioRepository.findById(scenarioId).ifPresent(entity -> {
            entity.setEventsEmitted(emitted);
            entity.setEventsFailed(failed);
            if (errorMessage != null) {
                String truncated = errorMessage.length() > 1000 ? errorMessage.substring(0, 1000) : errorMessage;
                entity.setErrorMessage(truncated);
            }
            if (terminalStatus != null && !entity.getStatus().isTerminal()) {
                entity.setStatus(terminalStatus);
                entity.setFinishedAt(clock.instant());
            }
            scenarioRepository.save(entity);
        }));
    }

    @Override
    public PageResponse<ScenarioResponse> listScenarios(int page, int size) {
        int clampedPage = Math.max(0, page);
        int clampedSize = Math.clamp(size, 1, 100);
        Page<ScenarioEntity> scenarios = scenarioRepository.findAllByOrderByStartedAtDesc(
                PageRequest.of(clampedPage, clampedSize));

        return PageResponse.from(scenarios, entity -> ScenarioMapper.toScenarioResponse(
                entity,
                ringRepository.countByScenarioId(entity.getId()),
                hardNegativeRepository.countByScenarioId(entity.getId())
        ));
    }

    @Override
    public ScenarioDetailResponse getScenario(String scenarioId) {
        ScenarioEntity entity = findScenarioOrThrow(scenarioId);
        List<GroundTruthRingResponse> rings = ringRepository.findByScenarioIdOrderByRingIdAsc(scenarioId)
                .stream()
                .map(ScenarioMapper::toRingResponse)
                .toList();
        List<HardNegativeGroupResponse> hardNegatives = hardNegativeRepository
                .findByScenarioIdOrderByGroupIdAsc(scenarioId)
                .stream()
                .map(ScenarioMapper::toHardNegativeResponse)
                .toList();

        return new ScenarioDetailResponse(
                ScenarioMapper.toScenarioResponse(entity, rings.size(), hardNegatives.size()),
                ScenarioMapper.parseConfig(entity.getConfigJson()),
                rings,
                hardNegatives
        );
    }

    @Override
    public ScenarioResponse stopScenario(String scenarioId) {
        AtomicBoolean flag = stopFlags.get(scenarioId);
        if (flag != null) {
            flag.set(true);
        }
        return txTemplate.execute(status -> {
            ScenarioEntity entity = findScenarioOrThrow(scenarioId);
            if (entity.getStatus() == ScenarioStatus.RUNNING) {
                entity.setStatus(ScenarioStatus.STOPPED);
                entity.setFinishedAt(clock.instant());
                scenarioRepository.save(entity);
            }
            return ScenarioMapper.toScenarioResponse(
                    entity,
                    ringRepository.countByScenarioId(scenarioId),
                    hardNegativeRepository.countByScenarioId(scenarioId)
            );
        });
    }

    @Override
    public ScenarioEvaluationResponse evaluateScenario(
            String scenarioId,
            EvaluateDetectionsRequest detectionsRequest
    ) {
        ScenarioEntity scenario = findScenarioOrThrow(scenarioId);
        List<GroundTruthRingResponse> rings = ringRepository.findByScenarioIdOrderByRingIdAsc(scenarioId)
                .stream()
                .map(ScenarioMapper::toRingResponse)
                .toList();
        List<HardNegativeGroupResponse> hardNegatives = hardNegativeRepository
                .findByScenarioIdOrderByGroupIdAsc(scenarioId)
                .stream()
                .map(ScenarioMapper::toHardNegativeResponse)
                .toList();

        double threshold = (detectionsRequest != null && detectionsRequest.overlapThreshold() != null)
                ? detectionsRequest.overlapThreshold()
                : properties.ringDetectionOverlapThreshold();

        List<DetectedAlertCandidate> detections = (detectionsRequest != null && detectionsRequest.detections() != null)
                ? detectionsRequest.detections()
                : List.of();

        Set<String> allFraudAccounts = new HashSet<>();
        for (GroundTruthRingResponse ring : rings) {
            allFraudAccounts.addAll(ring.accountIds());
        }

        // 1. Ring recall & latency per ground-truth ring
        List<RingMatchSummary> matches = new ArrayList<>(rings.size());
        List<Long> latenciesMs = new ArrayList<>();
        int detectedRingCount = 0;

        for (GroundTruthRingResponse ring : rings) {
            Set<String> ringAccounts = new HashSet<>(ring.accountIds());
            DetectedAlertCandidate bestCandidate = null;
            double bestCoverage = 0.0;

            for (DetectedAlertCandidate det : detections) {
                int shared = countIntersection(ringAccounts, det.accountIds());
                double coverage = ringAccounts.isEmpty() ? 0.0 : (double) shared / ringAccounts.size();
                if (coverage > bestCoverage) {
                    bestCoverage = coverage;
                    bestCandidate = det;
                }
            }

            boolean detected = bestCandidate != null && bestCoverage >= threshold;
            Long latencyMs = null;
            if (detected) {
                detectedRingCount++;
                if (bestCandidate.alertedAt() != null) {
                    long rawMs = Duration.between(ring.patternCompletedAt(), bestCandidate.alertedAt()).toMillis();
                    latencyMs = Math.max(0L, rawMs);
                    latenciesMs.add(latencyMs);
                }
            }

            matches.add(new RingMatchSummary(
                    ring.ringId(),
                    ring.pattern(),
                    ring.accountCount(),
                    detected,
                    detected ? bestCandidate.clusterId() : null,
                    bestCoverage,
                    latencyMs
            ));
        }

        double ringRecall = rings.isEmpty() ? 1.0 : (double) detectedRingCount / rings.size();

        // 2. Ring precision (share of detections whose member purity against true fraud accounts >= threshold)
        int truePositiveDetections = 0;
        for (DetectedAlertCandidate det : detections) {
            int fraudHits = countIntersection(det.accountIds(), allFraudAccounts);
            double purity = det.accountIds().isEmpty() ? 0.0 : (double) fraudHits / det.accountIds().size();
            if (purity >= threshold) {
                truePositiveDetections++;
            }
        }
        double ringPrecision = detections.isEmpty() ? 0.0 : (double) truePositiveDetections / detections.size();

        // 3. Hard-negative false-positive rate (hard-negative groups caught in any raised detection)
        int fpHardNegatives = 0;
        for (HardNegativeGroupResponse hn : hardNegatives) {
            Set<String> hnAccounts = new HashSet<>(hn.accountIds());
            int minTriggerOverlap = Math.min(2, hnAccounts.size());
            boolean falselyFlagged = detections.stream()
                    .anyMatch(det -> countIntersection(hnAccounts, det.accountIds()) >= minTriggerOverlap);
            if (falselyFlagged) {
                fpHardNegatives++;
            }
        }
        double hnFpr = hardNegatives.isEmpty() ? 0.0 : (double) fpHardNegatives / hardNegatives.size();

        Collections.sort(latenciesMs);
        Long p50 = percentile(latenciesMs, 0.50);
        Long p95 = percentile(latenciesMs, 0.95);

        return new ScenarioEvaluationResponse(
                scenarioId,
                scenario.getSeed(),
                threshold,
                rings.size(),
                detectedRingCount,
                ringRecall,
                detections.size(),
                truePositiveDetections,
                ringPrecision,
                hardNegatives.size(),
                fpHardNegatives,
                hnFpr,
                p50,
                p95,
                matches,
                clock.instant()
        );
    }

    private ScenarioEntity findScenarioOrThrow(String scenarioId) {
        return scenarioRepository.findById(scenarioId)
                .orElseThrow(() -> new ResourceNotFoundException("Scenario not found: " + scenarioId));
    }

    private static int countIntersection(Set<String> a, Set<String> b) {
        Set<String> smaller = a.size() <= b.size() ? a : b;
        Set<String> larger = a.size() <= b.size() ? b : a;
        int count = 0;
        for (String s : smaller) {
            if (larger.contains(s)) {
                count++;
            }
        }
        return count;
    }

    private static Long percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) {
            return null;
        }
        int idx = (int) Math.ceil(p * sorted.size()) - 1;
        return sorted.get(Math.clamp(idx, 0, sorted.size() - 1));
    }
}


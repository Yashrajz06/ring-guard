package com.ringwatch.graphbuilder.service.impl;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.graphbuilder.config.GraphBuilderProperties;
import com.ringwatch.graphbuilder.exception.ResourceNotFoundException;
import com.ringwatch.graphbuilder.response.ClusterDetailResponse;
import com.ringwatch.graphbuilder.response.ClusterDetailResponse.AccountActivityItem;
import com.ringwatch.graphbuilder.response.ClusterDetailResponse.ClusterMemberItem;
import com.ringwatch.graphbuilder.response.ClusterSummaryResponse;
import com.ringwatch.graphbuilder.response.EntityNeighborhoodResponse;
import com.ringwatch.graphbuilder.response.EntityNeighborhoodResponse.EntityNodeItem;
import com.ringwatch.graphbuilder.response.EntityNeighborhoodResponse.NeighborEdgeItem;
import com.ringwatch.graphbuilder.response.GraphStatsResponse;
import com.ringwatch.graphbuilder.response.PageResponse;
import com.ringwatch.graphbuilder.response.RebuildResponse;
import com.ringwatch.graphbuilder.response.SnapshotMetadataResponse;
import com.ringwatch.graphbuilder.response.SubgraphResponse;
import com.ringwatch.graphbuilder.response.SubgraphResponse.SubgraphEdge;
import com.ringwatch.graphbuilder.response.SubgraphResponse.SubgraphNode;
import com.ringwatch.graphbuilder.service.ClusterOutboxRelayService;
import com.ringwatch.graphbuilder.service.GraphCoordinatorService;
import com.ringwatch.graphbuilder.service.GraphPersistenceService;
import com.ringwatch.graphbuilder.service.SnapshotStorageService;
import com.ringwatch.graphbuilder.utils.AccountActivityTracker;
import com.ringwatch.graphcore.domain.EdgeStrength;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.model.GraphEdge;
import com.ringwatch.graphcore.model.GraphNode;
import com.ringwatch.graphcore.model.GraphSnapshot;
import com.ringwatch.graphcore.response.EventApplyResult;
import com.ringwatch.graphcore.response.RebuildResult;
import com.ringwatch.graphcore.service.FraudGraphEngine;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

@Service
public class GraphCoordinatorServiceImpl implements GraphCoordinatorService {

    private static final Logger log = LoggerFactory.getLogger(GraphCoordinatorServiceImpl.class);

    private static final Comparator<ClusterView> CLUSTER_RANK_ORDER = Comparator
            .comparingInt(ClusterView::accountCount).reversed()
            .thenComparing(ClusterView::updatedAt, Comparator.reverseOrder())
            .thenComparing(ClusterView::clusterId);

    private static final Comparator<GraphEdge> EDGE_PRIORITY_ORDER = Comparator
            .comparing((GraphEdge e) -> e.strength() == EdgeStrength.STRONG ? 0 : 1)
            .thenComparing(Comparator.comparingDouble(GraphEdge::weight).reversed())
            .thenComparing(Comparator.comparingLong(GraphEdge::count).reversed())
            .thenComparing(GraphEdge::key);

    private final FraudGraphEngine engine;
    private final GraphPersistenceService persistenceService;
    private final ClusterOutboxRelayService outboxRelayService;
    private final SnapshotStorageService snapshotStorageService;
    private final GraphBuilderProperties properties;
    private final IdentifierHasher identifierHasher;
    private final Clock clock;

    private final AccountActivityTracker activityTracker = new AccountActivityTracker();
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    private final AtomicInteger gaugeNodes = new AtomicInteger();
    private final AtomicInteger gaugeAccounts = new AtomicInteger();
    private final AtomicInteger gaugeEdges = new AtomicInteger();
    private final AtomicInteger gaugeClusters = new AtomicInteger();
    private final AtomicInteger gaugeSupernodes = new AtomicInteger();

    private final AtomicLong eventsProcessed = new AtomicLong();
    private final AtomicLong duplicateEvents = new AtomicLong();
    private final AtomicLong lateEvents = new AtomicLong();
    private final AtomicLong clusterChangesEmitted = new AtomicLong();
    private final AtomicLong lastKafkaOffset = new AtomicLong(0L);

    private final Counter processedCounter;
    private final Counter duplicateCounter;
    private final Counter lateCounter;
    private final Counter clusterChangesCounter;

    public GraphCoordinatorServiceImpl(
            FraudGraphEngine engine,
            GraphPersistenceService persistenceService,
            ClusterOutboxRelayService outboxRelayService,
            SnapshotStorageService snapshotStorageService,
            GraphBuilderProperties properties,
            IdentifierHasher identifierHasher,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.persistenceService = Objects.requireNonNull(persistenceService, "persistenceService");
        this.outboxRelayService = Objects.requireNonNull(outboxRelayService, "outboxRelayService");
        this.snapshotStorageService = Objects.requireNonNull(snapshotStorageService, "snapshotStorageService");
        this.properties = Objects.requireNonNull(properties, "properties");
        this.identifierHasher = Objects.requireNonNull(identifierHasher, "identifierHasher");
        this.clock = Objects.requireNonNull(clock, "clock");

        Gauge.builder("ringwatch.graph.nodes", gaugeNodes, AtomicInteger::get).register(meterRegistry);
        Gauge.builder("ringwatch.graph.accounts", gaugeAccounts, AtomicInteger::get).register(meterRegistry);
        Gauge.builder("ringwatch.graph.edges", gaugeEdges, AtomicInteger::get).register(meterRegistry);
        Gauge.builder("ringwatch.graph.clusters", gaugeClusters, AtomicInteger::get).register(meterRegistry);
        Gauge.builder("ringwatch.graph.supernodes", gaugeSupernodes, AtomicInteger::get).register(meterRegistry);

        this.processedCounter = Counter.builder("ringwatch.graph.events.processed").register(meterRegistry);
        this.duplicateCounter = Counter.builder("ringwatch.graph.events.duplicate").register(meterRegistry);
        this.lateCounter = Counter.builder("ringwatch.graph.events.late").register(meterRegistry);
        this.clusterChangesCounter = Counter.builder("ringwatch.graph.clusters.changes").register(meterRegistry);
    }

    @Override
    public EventApplyResult processAcceptedEvent(EventAccepted event) {
        return processAcceptedEvent(event, lastKafkaOffset.get());
    }

    @Override
    public EventApplyResult processAcceptedEvent(EventAccepted event, long kafkaOffset) {
        Objects.requireNonNull(event, "event");
        boolean hasClusterChanges = false;
        EventApplyResult result;

        rwLock.writeLock().lock();
        try {
            if (kafkaOffset > lastKafkaOffset.get()) {
                lastKafkaOffset.set(kafkaOffset);
            }
            result = engine.applyEvent(event);
            if (result.duplicate()) {
                duplicateEvents.incrementAndGet();
                duplicateCounter.increment();
                return result;
            }

            activityTracker.record(event);
            eventsProcessed.incrementAndGet();
            processedCounter.increment();

            if (result.late()) {
                lateEvents.incrementAndGet();
                lateCounter.increment();
            }

            Set<String> changedClusterIds = new LinkedHashSet<>();
            if (!result.clusterChanges().isEmpty()) {
                hasClusterChanges = true;
                clusterChangesEmitted.addAndGet(result.clusterChanges().size());
                clusterChangesCounter.increment(result.clusterChanges().size());
                for (ClusterChanged change : result.clusterChanges()) {
                    changedClusterIds.add(change.clusterId());
                    // Spec §22 Milestone 1 step 5: explicit log line when an injected ring forms/grows/merges a cluster.
                    log.info(
                            "[RINGWATCH-CLUSTER] change={} clusterId={} accounts={} members={} graphVersion={} triggerEventId={}",
                            change.changeType(),
                            change.clusterId(),
                            change.accountCount(),
                            change.size(),
                            change.graphVersion(),
                            change.triggeringEventId()
                    );
                }
            }

            List<ClusterView> changedActiveClusters = changedClusterIds.stream()
                    .map(engine::findCluster)
                    .flatMap(Optional::stream)
                    .toList();

            persistenceService.persistIncrementalUpdate(
                    result,
                    activityTracker.find(event.accountId()).orElse(null),
                    changedActiveClusters
            );

            syncGaugesLocked();
        } finally {
            rwLock.writeLock().unlock();
        }

        if (hasClusterChanges && Boolean.TRUE.equals(properties.outboxRelayEnabled())) {
            outboxRelayService.relayPendingChanges();
        }
        return result;
    }

    @Override
    public RebuildResponse triggerRebuild(Instant referenceTime) {
        Instant effectiveTime = referenceTime != null ? referenceTime : clock.instant();
        RebuildResult result;
        boolean hasClusterChanges = false;

        rwLock.writeLock().lock();
        try {
            result = engine.rebuild(effectiveTime);
            if (!result.clusterChanges().isEmpty()) {
                hasClusterChanges = true;
                clusterChangesEmitted.addAndGet(result.clusterChanges().size());
                clusterChangesCounter.increment(result.clusterChanges().size());
                for (ClusterChanged change : result.clusterChanges()) {
                    log.info(
                            "[RINGWATCH-REBUILD] change={} clusterId={} accounts={} members={} related={} graphVersion={}",
                            change.changeType(),
                            change.clusterId(),
                            change.accountCount(),
                            change.size(),
                            change.relatedClusterIds(),
                            change.graphVersion()
                    );
                }
            }

            persistenceService.persistRebuildState(
                    result,
                    engine.exportSnapshot(),
                    engine.allClusters()
            );

            syncGaugesLocked();
        } finally {
            rwLock.writeLock().unlock();
        }

        if (hasClusterChanges && Boolean.TRUE.equals(properties.outboxRelayEnabled())) {
            outboxRelayService.relayPendingChanges();
        }

        return new RebuildResponse(
                result.referenceTime(),
                result.prunedEdgeCount(),
                result.prunedNodeCount(),
                result.activeClusterCount(),
                result.graphVersion(),
                result.clusterChanges()
        );
    }

    @Override
    public SnapshotMetadataResponse createSnapshot() {
        rwLock.readLock().lock();
        try {
            GraphSnapshot snapshot = engine.exportSnapshot();
            List<AccountActivityTracker.AccountActivityView> activities = activityTracker.exportAll();
            return snapshotStorageService.saveSnapshot(snapshot, activities, lastKafkaOffset.get());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    @Override
    public SnapshotMetadataResponse restoreLatestSnapshot() {
        rwLock.writeLock().lock();
        try {
            SnapshotStorageService.StoredSnapshotBundle bundle = snapshotStorageService.loadLatestSnapshot()
                    .orElseThrow(() -> new ResourceNotFoundException("No stored snapshot available to restore"));
            engine.restoreSnapshot(bundle.snapshot());
            activityTracker.restoreAll(bundle.accountActivities());
            lastKafkaOffset.set(bundle.kafkaOffset());
            syncGaugesLocked();
            return new SnapshotMetadataResponse(
                    bundle.id(),
                    bundle.s3Key(),
                    bundle.kafkaOffset(),
                    bundle.snapshot().graphVersion(),
                    bundle.snapshot().nodes().size(),
                    bundle.snapshot().edges().size(),
                    bundle.snapshot().clusters().size(),
                    bundle.recoveryDurationMs(),
                    bundle.createdAt()
            );
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    @Override
    public List<SnapshotMetadataResponse> listSnapshots() {
        return snapshotStorageService.listSnapshots();
    }

    @Override
    public boolean hydrateFromDatabase() {
        rwLock.writeLock().lock();
        try {
            Optional<GraphPersistenceService.HydratedGraphState> stateOpt =
                    persistenceService.loadHydrationState();
            if (stateOpt.isEmpty()) {
                return false;
            }
            GraphPersistenceService.HydratedGraphState state = stateOpt.get();
            engine.restoreSnapshot(state.snapshot());
            activityTracker.restoreAll(state.accountActivities());
            syncGaugesLocked();
            return true;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    @Override
    public void clearInMemoryState() {
        rwLock.writeLock().lock();
        try {
            engine.restoreSnapshot(new GraphSnapshot(
                    GraphSnapshot.CURRENT_VERSION,
                    0L,
                    1L,
                    Instant.EPOCH,
                    List.of(),
                    List.of(),
                    Map.of(),
                    List.of(),
                    List.of()
            ));
            activityTracker.clear();
            lastKafkaOffset.set(0L);
            syncGaugesLocked();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    @Override
    public PageResponse<ClusterSummaryResponse> listClusters(int page, int size, Integer minAccounts) {
        int threshold = minAccounts != null
                ? Math.max(1, minAccounts)
                : properties.minAccountsForCluster();

        rwLock.readLock().lock();
        try {
            List<ClusterSummaryResponse> filtered = engine.allClusters().stream()
                    .filter(c -> c.accountCount() >= threshold)
                    .sorted(CLUSTER_RANK_ORDER)
                    .map(this::toSummary)
                    .toList();
            return PageResponse.of(filtered, page, size);
        } finally {
            rwLock.readLock().unlock();
        }
    }

    @Override
    public ClusterDetailResponse getClusterDetail(String clusterId) {
        rwLock.readLock().lock();
        try {
            ClusterView cluster = requireClusterLocked(clusterId);
            List<GraphEdge> strongEdges = cluster.strongEdges();
            List<GraphEdge> supportingEdges = cluster.supportingEdges();
            List<GraphEdge> allEdges = cluster.edges();

            double avgStrongWeight = averageWeight(strongEdges);
            double avgAllWeight = averageWeight(allEdges);

            Map<EntityId, Set<String>> deviceAccounts = new HashMap<>();
            Map<EntityId, Set<String>> cardAccounts = new HashMap<>();
            for (GraphEdge edge : allEdges) {
                EntityType idType = edge.identifierType();
                if (idType == EntityType.DEVICE) {
                    deviceAccounts.computeIfAbsent(edge.identifier(), k -> new HashSet<>())
                            .add(edge.account().value());
                } else if (idType == EntityType.CARD) {
                    cardAccounts.computeIfAbsent(edge.identifier(), k -> new HashSet<>())
                            .add(edge.account().value());
                }
            }
            int uniqueDeviceCount = deviceAccounts.size();
            int sharedDeviceCount = (int) deviceAccounts.values().stream().filter(s -> s.size() >= 2).count();
            int uniqueCardCount = cardAccounts.size();
            int sharedCardCount = (int) cardAccounts.values().stream().filter(s -> s.size() >= 2).count();

            List<ClusterMemberItem> members = cluster.members().stream()
                    .map(id -> engine.findNode(id)
                            .map(n -> new ClusterMemberItem(
                                    n.id().canonical(),
                                    n.id().type(),
                                    n.id().value(),
                                    n.degree(),
                                    n.supernode(),
                                    n.firstSeen(),
                                    n.lastSeen()
                            ))
                            .orElse(null))
                    .filter(Objects::nonNull)
                    .toList();

            long totalLogins = 0L;
            long totalPayments = 0L;
            long totalChargebacks = 0L;
            BigDecimal totalPaymentAmount = BigDecimal.ZERO;
            List<AccountActivityItem> activities = new ArrayList<>(cluster.accountCount());

            for (String accountId : cluster.accountIds()) {
                AccountActivityTracker.AccountActivityView view = activityTracker.find(accountId).orElse(null);
                if (view != null) {
                    totalLogins += view.loginCount();
                    totalPayments += view.paymentCount();
                    totalChargebacks += view.chargebackCount();
                    totalPaymentAmount = totalPaymentAmount.add(view.totalPaymentAmount());
                    activities.add(new AccountActivityItem(
                            view.accountId(),
                            view.accountCreatedAt(),
                            view.firstEventAt(),
                            view.lastEventAt(),
                            view.loginCount(),
                            view.paymentCount(),
                            view.chargebackCount(),
                            view.totalPaymentAmount()
                    ));
                }
            }

            return new ClusterDetailResponse(
                    cluster.clusterId(),
                    cluster.size(),
                    cluster.accountCount(),
                    List.copyOf(cluster.accountIds()),
                    members,
                    strongEdges.size(),
                    supportingEdges.size(),
                    avgStrongWeight,
                    avgAllWeight,
                    uniqueDeviceCount,
                    sharedDeviceCount,
                    uniqueCardCount,
                    sharedCardCount,
                    totalLogins,
                    totalPayments,
                    totalChargebacks,
                    totalPaymentAmount,
                    List.copyOf(activities),
                    engine.graphVersion(),
                    cluster.createdAt(),
                    cluster.updatedAt()
            );
        } finally {
            rwLock.readLock().unlock();
        }
    }

    @Override
    public SubgraphResponse getClusterSubgraph(String clusterId, Integer maxNodes) {
        int effectiveMax = maxNodes == null
                ? properties.defaultMaxGraphNodes()
                : Math.clamp(maxNodes, 1, properties.hardMaxGraphNodes());

        rwLock.readLock().lock();
        try {
            ClusterView cluster = requireClusterLocked(clusterId);
            List<GraphEdge> sortedEdges = cluster.edges().stream()
                    .sorted(EDGE_PRIORITY_ORDER)
                    .toList();

            Set<EntityId> allClusterVertices = new LinkedHashSet<>(cluster.members());
            Map<EntityId, Integer> identifierAccountReach = new HashMap<>();
            Map<EntityId, Double> identifierMaxWeight = new HashMap<>();
            Set<EntityId> strongIdentifiers = new HashSet<>();
            Map<EntityId, Integer> accountStrongDegree = new HashMap<>();

            for (GraphEdge edge : sortedEdges) {
                allClusterVertices.add(edge.account());
                allClusterVertices.add(edge.identifier());
                identifierAccountReach.merge(edge.identifier(), 1, Integer::sum);
                identifierMaxWeight.merge(edge.identifier(), edge.weight(), Math::max);
                if (edge.strength() == EdgeStrength.STRONG) {
                    strongIdentifiers.add(edge.identifier());
                    accountStrongDegree.merge(edge.account(), 1, Integer::sum);
                }
            }

            Comparator<EntityId> identifierOrder = Comparator
                    .<EntityId>comparingDouble(id -> identifierMaxWeight.getOrDefault(id, 0.0)).reversed()
                    .thenComparing(Comparator.<EntityId>comparingInt(id -> identifierAccountReach.getOrDefault(id, 0)).reversed())
                    .thenComparing(Comparator.naturalOrder());

            Comparator<EntityId> accountOrder = Comparator
                    .<EntityId>comparingInt(id -> accountStrongDegree.getOrDefault(id, 0)).reversed()
                    .thenComparing(Comparator.naturalOrder());

            LinkedHashSet<EntityId> prioritized = new LinkedHashSet<>();
            strongIdentifiers.stream()
                    .filter(id -> identifierAccountReach.getOrDefault(id, 0) >= 2)
                    .sorted(identifierOrder)
                    .forEach(prioritized::add);

            cluster.accountIds().stream()
                    .map(EntityId::account)
                    .sorted(accountOrder)
                    .forEach(prioritized::add);

            strongIdentifiers.stream()
                    .filter(id -> identifierAccountReach.getOrDefault(id, 0) < 2)
                    .sorted(identifierOrder)
                    .forEach(prioritized::add);

            identifierAccountReach.keySet().stream()
                    .filter(id -> !strongIdentifiers.contains(id) && identifierAccountReach.getOrDefault(id, 0) >= 2)
                    .sorted(identifierOrder)
                    .forEach(prioritized::add);

            allClusterVertices.stream()
                    .sorted()
                    .forEach(prioritized::add);

            Set<EntityId> selectedIds = new LinkedHashSet<>();
            for (EntityId candidate : prioritized) {
                if (selectedIds.size() >= effectiveMax) {
                    break;
                }
                selectedIds.add(candidate);
            }

            boolean truncated = selectedIds.size() < allClusterVertices.size();

            List<SubgraphNode> nodes = selectedIds.stream()
                    .map(id -> engine.findNode(id)
                            .map(n -> new SubgraphNode(
                                    n.id().canonical(),
                                    n.id().type(),
                                    n.id().value(),
                                    formatNodeLabel(n.id()),
                                    n.degree(),
                                    n.supernode(),
                                    cluster.members().contains(n.id()),
                                    n.firstSeen(),
                                    n.lastSeen()
                            ))
                            .orElse(null))
                    .filter(Objects::nonNull)
                    .toList();

            List<SubgraphEdge> edges = sortedEdges.stream()
                    .filter(e -> selectedIds.contains(e.account()) && selectedIds.contains(e.identifier()))
                    .map(e -> new SubgraphEdge(
                            e.account().canonical(),
                            e.identifier().canonical(),
                            e.identifierType(),
                            e.weight(),
                            e.count(),
                            e.strength(),
                            e.firstSeen(),
                            e.lastSeen()
                    ))
                    .toList();

            return new SubgraphResponse(
                    cluster.clusterId(),
                    allClusterVertices.size(),
                    sortedEdges.size(),
                    effectiveMax,
                    truncated,
                    nodes,
                    edges
            );
        } finally {
            rwLock.readLock().unlock();
        }
    }

    @Override
    public EntityNeighborhoodResponse getEntityNeighborhood(EntityType type, String identifier, boolean raw) {
        Objects.requireNonNull(type, "type");
        if (identifier == null || identifier.isBlank()) {
            throw new IllegalArgumentException("identifier must not be blank");
        }

        String resolvedValue = (type == EntityType.ACCOUNT || !raw)
                ? identifier.trim()
                : identifierHasher.hash(type, identifier);
        EntityId targetId = EntityId.of(type, resolvedValue);

        rwLock.readLock().lock();
        try {
            GraphNode center = engine.findNode(targetId)
                    .orElseThrow(() -> new ResourceNotFoundException("Entity not found: " + targetId.canonical()));

            String centerClusterId = engine.findClusterContaining(targetId)
                    .map(ClusterView::clusterId)
                    .orElse(null);

            EntityNodeItem centerItem = toEntityNodeItem(center, centerClusterId);

            List<GraphEdge> incident = engine.edgesOf(targetId).stream()
                    .sorted(EDGE_PRIORITY_ORDER)
                    .toList();

            List<NeighborEdgeItem> edgeItems = incident.stream()
                    .map(e -> new NeighborEdgeItem(
                            e.account().value(),
                            e.identifier().canonical(),
                            e.identifierType(),
                            e.weight(),
                            e.count(),
                            e.strength(),
                            e.firstSeen(),
                            e.lastSeen()
                    ))
                    .toList();

            Set<EntityId> seenNeighbors = new LinkedHashSet<>();
            List<EntityNodeItem> neighborItems = new ArrayList<>();
            for (GraphEdge edge : incident) {
                EntityId neighborId = edge.account().equals(targetId) ? edge.identifier() : edge.account();
                if (seenNeighbors.add(neighborId)) {
                    engine.findNode(neighborId).ifPresent(neighborNode -> {
                        String neighborClusterId = engine.findClusterContaining(neighborId)
                                .map(ClusterView::clusterId)
                                .orElse(null);
                        neighborItems.add(toEntityNodeItem(neighborNode, neighborClusterId));
                    });
                }
            }

            return new EntityNeighborhoodResponse(
                    centerItem,
                    centerClusterId,
                    edgeItems,
                    List.copyOf(neighborItems)
            );
        } finally {
            rwLock.readLock().unlock();
        }
    }

    @Override
    public GraphStatsResponse getStats() {
        rwLock.readLock().lock();
        try {
            return new GraphStatsResponse(
                    engine.nodeCount(),
                    engine.accountCount(),
                    engine.edgeCount(),
                    engine.clusterCount(),
                    engine.supernodeCount(),
                    engine.graphVersion(),
                    eventsProcessed.get(),
                    duplicateEvents.get(),
                    lateEvents.get(),
                    clusterChangesEmitted.get(),
                    outboxRelayService.countPending(),
                    outboxRelayService.countPublished(),
                    clock.instant()
            );
        } finally {
            rwLock.readLock().unlock();
        }
    }

    private ClusterView requireClusterLocked(String clusterId) {
        return engine.findCluster(clusterId)
                .orElseThrow(() -> new ResourceNotFoundException("Cluster not found: " + clusterId));
    }

    private ClusterSummaryResponse toSummary(ClusterView c) {
        List<GraphEdge> strong = c.strongEdges();
        List<GraphEdge> supporting = c.supportingEdges();
        return new ClusterSummaryResponse(
                c.clusterId(),
                c.size(),
                c.accountCount(),
                strong.size(),
                supporting.size(),
                averageWeight(strong),
                c.createdAt(),
                c.updatedAt()
        );
    }

    private static double averageWeight(List<GraphEdge> edges) {
        if (edges.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (GraphEdge e : edges) {
            sum += e.weight();
        }
        return sum / edges.size();
    }

    private static String formatNodeLabel(EntityId id) {
        if (id.isAccount()) {
            return id.value();
        }
        String v = id.value();
        String shortHash = v.length() > 8 ? v.substring(0, 8) + "…" : v;
        return id.type().name().toLowerCase(Locale.ROOT) + ":" + shortHash;
    }

    private static EntityNodeItem toEntityNodeItem(GraphNode node, String clusterId) {
        return new EntityNodeItem(
                node.id().canonical(),
                node.id().type(),
                node.id().value(),
                node.degree(),
                node.supernode(),
                clusterId,
                node.firstSeen(),
                node.lastSeen()
        );
    }

    private void syncGaugesLocked() {
        gaugeNodes.set(engine.nodeCount());
        gaugeAccounts.set(engine.accountCount());
        gaugeEdges.set(engine.edgeCount());
        gaugeClusters.set(engine.clusterCount());
        gaugeSupernodes.set(engine.supernodeCount());
    }
}

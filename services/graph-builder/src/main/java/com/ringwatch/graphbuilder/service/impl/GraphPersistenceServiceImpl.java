package com.ringwatch.graphbuilder.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.graphbuilder.domain.ClusterStatus;
import com.ringwatch.graphbuilder.model.AccountActivityRecordEntity;
import com.ringwatch.graphbuilder.model.ClusterMemberEntity;
import com.ringwatch.graphbuilder.model.ClusterOutboxEntity;
import com.ringwatch.graphbuilder.model.ClusterRecordEntity;
import com.ringwatch.graphbuilder.model.GraphEdgeRecord;
import com.ringwatch.graphbuilder.model.GraphEntityRecord;
import com.ringwatch.graphbuilder.repository.AccountActivityRecordRepository;
import com.ringwatch.graphbuilder.repository.ClusterMemberRepository;
import com.ringwatch.graphbuilder.repository.ClusterOutboxRepository;
import com.ringwatch.graphbuilder.repository.ClusterRecordRepository;
import com.ringwatch.graphbuilder.repository.GraphEdgeRepository;
import com.ringwatch.graphbuilder.repository.GraphEntityRepository;
import com.ringwatch.graphbuilder.service.GraphPersistenceService;
import com.ringwatch.graphbuilder.utils.AccountActivityTracker.AccountActivityView;
import com.ringwatch.graphcore.domain.EdgeStrength;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.model.EdgeKey;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.model.GraphEdge;
import com.ringwatch.graphcore.model.GraphNode;
import com.ringwatch.graphcore.model.GraphSnapshot;
import com.ringwatch.graphcore.response.EventApplyResult;
import com.ringwatch.graphcore.response.RebuildResult;
import com.ringwatch.graphcore.service.UnionFind;
import com.ringwatch.graphcore.service.impl.DisjointSetUnionFind;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class GraphPersistenceServiceImpl implements GraphPersistenceService {

    private final GraphEntityRepository entityRepository;
    private final GraphEdgeRepository edgeRepository;
    private final ClusterRecordRepository clusterRepository;
    private final ClusterMemberRepository clusterMemberRepository;
    private final ClusterOutboxRepository clusterOutboxRepository;
    private final AccountActivityRecordRepository accountActivityRepository;
    private final Clock clock;

    public GraphPersistenceServiceImpl(
            GraphEntityRepository entityRepository,
            GraphEdgeRepository edgeRepository,
            ClusterRecordRepository clusterRepository,
            ClusterMemberRepository clusterMemberRepository,
            ClusterOutboxRepository clusterOutboxRepository,
            AccountActivityRecordRepository accountActivityRepository,
            Clock clock
    ) {
        this.entityRepository = entityRepository;
        this.edgeRepository = edgeRepository;
        this.clusterRepository = clusterRepository;
        this.clusterMemberRepository = clusterMemberRepository;
        this.clusterOutboxRepository = clusterOutboxRepository;
        this.accountActivityRepository = accountActivityRepository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void persistIncrementalUpdate(
            EventApplyResult applyResult,
            AccountActivityView accountActivity,
            List<ClusterView> changedActiveClusters
    ) {
        for (GraphNode node : applyResult.touchedNodes()) {
            upsertNodeRecord(node);
            if (node.supernode()) {
                List<GraphEdgeRecord> incidentRecords = edgeRepository.findByIdentifierId(node.id().canonical());
                for (GraphEdgeRecord rec : incidentRecords) {
                    if (rec.getStrength() != EdgeStrength.SUPPORTING) {
                        rec.setStrength(EdgeStrength.SUPPORTING);
                        edgeRepository.save(rec);
                    }
                }
            }
        }

        for (GraphEdge edge : applyResult.updatedEdges()) {
            upsertEdgeRecord(edge);
        }

        if (accountActivity != null) {
            upsertAccountActivity(accountActivity);
        }

        for (ClusterChanged change : applyResult.clusterChanges()) {
            if (change.changeType() == ClusterChanged.ChangeType.MERGED) {
                for (String absorbedId : change.relatedClusterIds()) {
                    clusterRepository.findById(absorbedId).ifPresent(absorbed -> {
                        absorbed.setStatus(ClusterStatus.MERGED);
                        absorbed.setUpdatedAt(change.emittedAt() != null ? change.emittedAt() : clock.instant());
                        clusterRepository.save(absorbed);
                    });
                    clusterMemberRepository.deleteByClusterId(absorbedId);
                }
            }
        }

        for (ClusterView cluster : changedActiveClusters) {
            upsertActiveClusterAndMembers(cluster);
        }

        enqueueOutboxChanges(applyResult.clusterChanges());
    }

    @Override
    @Transactional
    public void persistRebuildState(
            RebuildResult rebuildResult,
            GraphSnapshot snapshot,
            List<ClusterView> activeClusters
    ) {
        Set<String> activeNodeIds = new HashSet<>(snapshot.nodes().size());
        for (GraphNode node : snapshot.nodes()) {
            activeNodeIds.add(node.id().canonical());
            upsertNodeRecord(node);
        }
        for (GraphEntityRecord existing : entityRepository.findAll()) {
            if (!activeNodeIds.contains(existing.getId())) {
                entityRepository.delete(existing);
            }
        }

        Set<String> activeEdgeKeys = new HashSet<>(snapshot.edges().size());
        for (GraphEdge edge : snapshot.edges()) {
            String key = edge.account().canonical() + "|" + edge.identifier().canonical();
            activeEdgeKeys.add(key);
            upsertEdgeRecord(edge);
        }
        for (GraphEdgeRecord existing : edgeRepository.findAll()) {
            String key = existing.getAccountId() + "|" + existing.getIdentifierId();
            if (!activeEdgeKeys.contains(key)) {
                edgeRepository.delete(existing);
            }
        }

        Set<String> activeClusterIds = new HashSet<>(activeClusters.size());
        for (ClusterView cluster : activeClusters) {
            activeClusterIds.add(cluster.clusterId());
            upsertActiveClusterAndMembers(cluster);
        }

        for (ClusterRecordEntity existing : clusterRepository.findByStatusOrderByClusterIdAsc(ClusterStatus.ACTIVE)) {
            if (!activeClusterIds.contains(existing.getClusterId())) {
                existing.setStatus(ClusterStatus.DISSOLVED);
                existing.setSize(0);
                existing.setAccountCount(0);
                existing.setUpdatedAt(rebuildResult.referenceTime());
                clusterRepository.save(existing);
                clusterMemberRepository.deleteByClusterId(existing.getClusterId());
            }
        }

        enqueueOutboxChanges(rebuildResult.clusterChanges());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<HydratedGraphState> loadHydrationState() {
        List<GraphEntityRecord> entityRecords = entityRepository.findAll();
        if (entityRecords.isEmpty()) {
            return Optional.empty();
        }

        Map<EntityId, Boolean> supernodeById = new HashMap<>(entityRecords.size());
        Instant maxSeen = Instant.EPOCH;
        List<GraphNode> nodes = new ArrayList<>(entityRecords.size());
        for (GraphEntityRecord rec : entityRecords) {
            EntityId id = EntityId.parse(rec.getId());
            GraphNode node = new GraphNode(
                    id,
                    rec.getFirstSeen(),
                    rec.getLastSeen(),
                    rec.getDegree(),
                    rec.isSupernode()
            );
            nodes.add(node);
            supernodeById.put(id, rec.isSupernode());
            if (rec.getLastSeen().isAfter(maxSeen)) {
                maxSeen = rec.getLastSeen();
            }
        }
        nodes.sort(Comparator.comparing(GraphNode::id));

        List<GraphEdgeRecord> edgeRecords = edgeRepository.findAll();
        List<GraphEdge> edges = new ArrayList<>(edgeRecords.size());
        UnionFind<EntityId> uf = new DisjointSetUnionFind<>();
        for (GraphNode node : nodes) {
            uf.add(node.id());
        }

        for (GraphEdgeRecord rec : edgeRecords) {
            EntityId account = EntityId.parse(rec.getAccountId());
            EntityId identifier = EntityId.parse(rec.getIdentifierId());
            boolean identifierIsSupernode = supernodeById.getOrDefault(identifier, false);
            EdgeStrength effectiveStrength = identifierIsSupernode ? EdgeStrength.SUPPORTING : rec.getStrength();
            GraphEdge edge = new GraphEdge(
                    new EdgeKey(account, identifier),
                    rec.getFirstSeen(),
                    rec.getLastSeen(),
                    rec.getHitCount(),
                    rec.getWeight(),
                    effectiveStrength
            );
            edges.add(edge);
            if (effectiveStrength == EdgeStrength.STRONG) {
                uf.union(account, identifier);
            }
        }
        edges.sort(Comparator.comparing(GraphEdge::key));

        Map<String, List<EntityId>> membersByCluster = new HashMap<>();
        for (ClusterMemberEntity memberRec : clusterMemberRepository.findAll()) {
            EntityId memberId = EntityId.parse(memberRec.getEntityId());
            membersByCluster.computeIfAbsent(memberRec.getClusterId(), k -> new ArrayList<>())
                    .add(memberId);
        }

        // Ensure all persisted members of an active cluster are unioned together
        List<ClusterRecordEntity> activeClusterEntities =
                clusterRepository.findByStatusOrderByClusterIdAsc(ClusterStatus.ACTIVE);
        List<GraphSnapshot.ClusterRecord> snapshotClusters = new ArrayList<>(activeClusterEntities.size());

        for (ClusterRecordEntity cRec : activeClusterEntities) {
            List<EntityId> members = membersByCluster.getOrDefault(cRec.getClusterId(), List.of());
            if (!members.isEmpty()) {
                EntityId first = members.getFirst();
                for (int i = 1; i < members.size(); i++) {
                    uf.union(first, members.get(i));
                }
                EntityId root = uf.find(first);
                snapshotClusters.add(new GraphSnapshot.ClusterRecord(
                        cRec.getClusterId(),
                        root,
                        cRec.getSize(),
                        cRec.getAccountCount(),
                        cRec.getCreatedAt(),
                        cRec.getUpdatedAt()
                ));
            }
        }

        long maxClusterSeq = 0L;
        for (ClusterRecordEntity cRec : clusterRepository.findAll()) {
            maxClusterSeq = Math.max(maxClusterSeq, parseClusterSeq(cRec.getClusterId()));
        }
        long nextClusterSeq = maxClusterSeq + 1L;

        long maxOutboxVersion = clusterOutboxRepository.findMaxGraphVersion();
        long graphVersion = Math.max(maxOutboxVersion, (long) nodes.size() + edges.size());

        GraphSnapshot snapshot = new GraphSnapshot(
                GraphSnapshot.CURRENT_VERSION,
                graphVersion,
                nextClusterSeq,
                maxSeen,
                nodes,
                edges,
                uf.exportParents(),
                snapshotClusters,
                List.of()
        );

        List<AccountActivityView> activities = accountActivityRepository.findAll().stream()
                .map(a -> new AccountActivityView(
                        a.getAccountId(),
                        a.getAccountCreatedAt(),
                        a.getFirstEventAt(),
                        a.getLastEventAt(),
                        a.getLoginCount(),
                        a.getPaymentCount(),
                        a.getChargebackCount(),
                        a.getTotalPaymentAmount()
                ))
                .toList();

        return Optional.of(new HydratedGraphState(snapshot, activities));
    }

    private void upsertNodeRecord(GraphNode node) {
        String canonicalId = node.id().canonical();
        GraphEntityRecord rec = entityRepository.findById(canonicalId).orElse(null);
        if (rec == null) {
            rec = new GraphEntityRecord(
                    canonicalId,
                    node.id().type(),
                    node.id().value(),
                    node.firstSeen(),
                    node.lastSeen(),
                    node.degree(),
                    node.supernode()
            );
        } else {
            rec.setFirstSeen(node.firstSeen());
            rec.setLastSeen(node.lastSeen());
            rec.setDegree(node.degree());
            rec.setSupernode(node.supernode());
        }
        entityRepository.save(rec);
    }

    private void upsertEdgeRecord(GraphEdge edge) {
        String accountCanonical = edge.account().canonical();
        String identifierCanonical = edge.identifier().canonical();
        GraphEdgeRecord rec = edgeRepository
                .findByAccountIdAndIdentifierId(accountCanonical, identifierCanonical)
                .orElse(null);
        if (rec == null) {
            rec = new GraphEdgeRecord(
                    accountCanonical,
                    identifierCanonical,
                    edge.identifierType(),
                    edge.firstSeen(),
                    edge.lastSeen(),
                    edge.count(),
                    edge.weight(),
                    edge.strength()
            );
        } else {
            rec.setFirstSeen(edge.firstSeen());
            rec.setLastSeen(edge.lastSeen());
            rec.setHitCount(edge.count());
            rec.setWeight(edge.weight());
            rec.setStrength(edge.strength());
        }
        edgeRepository.save(rec);
    }

    private void upsertAccountActivity(AccountActivityView view) {
        AccountActivityRecordEntity rec = accountActivityRepository.findById(view.accountId()).orElse(null);
        if (rec == null) {
            rec = new AccountActivityRecordEntity(
                    view.accountId(),
                    view.accountCreatedAt(),
                    view.firstEventAt(),
                    view.lastEventAt(),
                    view.loginCount(),
                    view.paymentCount(),
                    view.chargebackCount(),
                    view.totalPaymentAmount()
            );
        } else {
            rec.setAccountCreatedAt(view.accountCreatedAt());
            rec.setFirstEventAt(view.firstEventAt());
            rec.setLastEventAt(view.lastEventAt());
            rec.setLoginCount(view.loginCount());
            rec.setPaymentCount(view.paymentCount());
            rec.setChargebackCount(view.chargebackCount());
            rec.setTotalPaymentAmount(view.totalPaymentAmount());
        }
        accountActivityRepository.save(rec);
    }

    private void upsertActiveClusterAndMembers(ClusterView cluster) {
        ClusterRecordEntity rec = clusterRepository.findById(cluster.clusterId()).orElse(null);
        if (rec == null) {
            rec = new ClusterRecordEntity(
                    cluster.clusterId(),
                    cluster.size(),
                    cluster.accountCount(),
                    ClusterStatus.ACTIVE,
                    cluster.createdAt(),
                    cluster.updatedAt()
            );
        } else {
            rec.setSize(cluster.size());
            rec.setAccountCount(cluster.accountCount());
            rec.setStatus(ClusterStatus.ACTIVE);
            rec.setUpdatedAt(cluster.updatedAt());
        }
        clusterRepository.save(rec);

        clusterMemberRepository.deleteByClusterId(cluster.clusterId());
        clusterMemberRepository.flush();

        List<ClusterMemberEntity> memberEntities = new ArrayList<>(cluster.size());
        for (EntityId memberId : cluster.members()) {
            memberEntities.add(new ClusterMemberEntity(
                    cluster.clusterId(),
                    memberId.canonical(),
                    memberId.type(),
                    cluster.updatedAt()
            ));
        }
        clusterMemberRepository.saveAll(memberEntities);
    }

    private void enqueueOutboxChanges(List<ClusterChanged> changes) {
        for (ClusterChanged change : changes) {
            if (clusterOutboxRepository.findByEventId(change.eventId()).isPresent()) {
                continue;
            }
            try {
                String json = ContractsJson.mapper().writeValueAsString(change);
                Instant now = change.emittedAt() != null ? change.emittedAt() : clock.instant();
                ClusterOutboxEntity outbox = new ClusterOutboxEntity(
                        change.eventId(),
                        change.clusterId(),
                        change.changeType(),
                        change.graphVersion(),
                        KafkaTopics.CLUSTERS_CHANGED,
                        json,
                        now
                );
                clusterOutboxRepository.save(outbox);
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("Failed to serialize ClusterChanged event " + change.eventId(), ex);
            }
        }
    }

    private static long parseClusterSeq(String clusterId) {
        if (clusterId != null && clusterId.startsWith("cl_")) {
            try {
                return Long.parseLong(clusterId.substring(3));
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }
}

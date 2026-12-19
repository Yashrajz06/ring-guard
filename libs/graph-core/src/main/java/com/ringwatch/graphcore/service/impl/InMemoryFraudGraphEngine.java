package com.ringwatch.graphcore.service.impl;

import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.event.ClusterChanged.ChangeType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.model.HashedIdentifier;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.domain.EdgeStrength;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.model.EdgeKey;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.model.GraphEdge;
import com.ringwatch.graphcore.model.GraphNode;
import com.ringwatch.graphcore.model.GraphSnapshot;
import com.ringwatch.graphcore.response.EventApplyResult;
import com.ringwatch.graphcore.response.RebuildResult;
import com.ringwatch.graphcore.service.EdgeWeightCalculator;
import com.ringwatch.graphcore.service.FraudGraphEngine;
import com.ringwatch.graphcore.service.UnionFind;
import com.ringwatch.graphcore.utils.BoundedEventIdSet;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Single-writer in-memory fraud graph engine implementing incremental union-find clustering,
 * IDF-style edge weighting, supernode controls, periodic expiry rebuilds, and state snapshots
 * (spec §8.1–8.4, §8.7–8.8).
 */
public final class InMemoryFraudGraphEngine implements FraudGraphEngine {

    private final GraphConfig config;
    private final EdgeWeightCalculator weightCalculator;
    private final UnionFind<EntityId> unionFind;
    private final BoundedEventIdSet seenEventIds;

    private final Map<EntityId, MutableNode> nodes = new LinkedHashMap<>();
    private final Map<EdgeKey, MutableEdge> edges = new LinkedHashMap<>();
    private final Map<EntityId, Set<EdgeKey>> adjacency = new LinkedHashMap<>();
    private final Map<String, ManagedCluster> clustersById = new LinkedHashMap<>();
    private final Map<EntityId, String> clusterIdByRoot = new LinkedHashMap<>();

    private int accountCount = 0;
    private int supernodeCount = 0;
    private long graphVersion = 0L;
    private long nextClusterSequence = 1L;
    private Instant maxEventTimeSeen = null;

    public InMemoryFraudGraphEngine() {
        this(GraphConfig.defaults());
    }

    public InMemoryFraudGraphEngine(GraphConfig config) {
        this(config, new IdfEdgeWeightCalculator(config));
    }

    public InMemoryFraudGraphEngine(GraphConfig config, EdgeWeightCalculator weightCalculator) {
        this.config = Objects.requireNonNull(config, "config");
        this.weightCalculator = Objects.requireNonNull(weightCalculator, "weightCalculator");
        this.unionFind = new DisjointSetUnionFind<>();
        this.seenEventIds = new BoundedEventIdSet(config.dedupeWindowSize());
    }

    @Override
    public GraphConfig config() {
        return config;
    }

    @Override
    public EventApplyResult applyEvent(EventAccepted event) {
        Objects.requireNonNull(event, "event");

        if (!seenEventIds.markSeen(event.eventId())) {
            return new EventApplyResult(
                    event.eventId(), true, false, graphVersion, List.of(), List.of(), List.of());
        }

        Instant occurredAt = event.occurredAt();
        boolean late = maxEventTimeSeen != null
                && occurredAt.isBefore(maxEventTimeSeen.minus(config.allowedLatenessWindow()));
        if (maxEventTimeSeen == null || occurredAt.isAfter(maxEventTimeSeen)) {
            maxEventTimeSeen = occurredAt;
        }

        graphVersion++;

        EntityId accountId = EntityId.account(event.accountId());
        MutableNode accountNode = upsertNode(accountId, occurredAt);
        unionFind.add(accountId);

        Set<HashedIdentifier> distinctIdentifiers = new LinkedHashSet<>(event.identifiers());
        List<MutableNode> touchedIdentifierNodes = new ArrayList<>(distinctIdentifiers.size());
        List<MutableEdge> touchedEdges = new ArrayList<>(distinctIdentifiers.size());

        for (HashedIdentifier hid : distinctIdentifiers) {
            EntityId identifierId = EntityId.of(hid.type(), hid.hash());
            MutableNode idNode = upsertNode(identifierId, occurredAt);
            unionFind.add(identifierId);

            EdgeKey edgeKey = new EdgeKey(accountId, identifierId);
            MutableEdge edge = upsertEdge(edgeKey, occurredAt, accountNode, idNode);

            touchedIdentifierNodes.add(idNode);
            touchedEdges.add(edge);
        }

        Instant expiryCutoff = maxEventTimeSeen.minus(config.edgeExpiryWindow());
        List<EdgeKey> mergePairs = collectStrongEdgesToMerge(touchedEdges, expiryCutoff);

        Instant emittedAt = event.receivedAt() != null ? event.receivedAt() : occurredAt;
        List<ClusterChanged> clusterChanges = applyIncrementalUnions(
                accountId, mergePairs, event.eventId(), event.receivedAt(), occurredAt, emittedAt);

        List<GraphNode> touchedNodeViews = new ArrayList<>(1 + touchedIdentifierNodes.size());
        touchedNodeViews.add(accountNode.toRecord());
        for (MutableNode idNode : touchedIdentifierNodes) {
            touchedNodeViews.add(idNode.toRecord());
        }

        List<GraphEdge> updatedEdgeViews = new ArrayList<>(touchedEdges.size());
        for (MutableEdge edge : touchedEdges) {
            updatedEdgeViews.add(toGraphEdge(edge));
        }

        return new EventApplyResult(
                event.eventId(), false, late, graphVersion, touchedNodeViews, updatedEdgeViews, clusterChanges);
    }

    private List<EdgeKey> collectStrongEdgesToMerge(List<MutableEdge> touchedEdges, Instant expiryCutoff) {
        List<EdgeKey> pairs = new ArrayList<>();
        for (MutableEdge edge : touchedEdges) {
            if (edge.lastSeen.isBefore(expiryCutoff)) {
                continue;
            }
            GraphEdge view = toGraphEdge(edge);
            if (!view.strength().mergesClusters()) {
                continue;
            }
            pairs.add(edge.key);
            // Also check active incident edges on this non-supernode identifier (bounded by supernodeDegreeCap)
            // in case population growth lifted earlier edges on this identifier across mergeThreshold.
            Set<EdgeKey> incident = adjacency.getOrDefault(edge.key.identifier(), Set.of());
            for (EdgeKey neighborKey : incident) {
                if (!neighborKey.equals(edge.key)) {
                    MutableEdge neighborEdge = edges.get(neighborKey);
                    if (neighborEdge != null && !neighborEdge.lastSeen.isBefore(expiryCutoff)) {
                        pairs.add(neighborKey);
                    }
                }
            }
        }
        return pairs;
    }

    private List<ClusterChanged> applyIncrementalUnions(
            EntityId accountId,
            List<EdgeKey> mergePairs,
            String triggeringEventId,
            Instant triggeringReceivedAt,
            Instant occurredAt,
            Instant emittedAt
    ) {
        if (mergePairs.isEmpty()) {
            return List.of();
        }

        // Capture existing clusters attached to any component about to be merged.
        Map<String, ManagedCluster> priorClusters = new LinkedHashMap<>();
        Set<EntityId> priorRoots = new LinkedHashSet<>();
        for (EdgeKey pair : mergePairs) {
            collectPriorCluster(pair.account(), priorRoots, priorClusters);
            collectPriorCluster(pair.identifier(), priorRoots, priorClusters);
        }

        for (EdgeKey pair : mergePairs) {
            unionFind.union(pair.account(), pair.identifier());
        }

        // All pairs touch identifiers linked to accountId, so they converge to a single root.
        EntityId finalRoot = unionFind.find(accountId);
        Set<EntityId> members = unionFind.membersOf(finalRoot);
        int newSize = members.size();
        int newAccountCount = countAccounts(members);

        if (newAccountCount < config.minAccountsForCluster()) {
            return List.of();
        }

        for (EntityId oldRoot : priorRoots) {
            clusterIdByRoot.remove(oldRoot);
        }

        if (priorClusters.isEmpty()) {
            String clusterId = allocateClusterId();
            ManagedCluster created = new ManagedCluster(
                    clusterId, finalRoot, newSize, newAccountCount, occurredAt, occurredAt);
            clustersById.put(clusterId, created);
            clusterIdByRoot.put(finalRoot, clusterId);
            return List.of(buildClusterChanged(
                    clusterId, ChangeType.CREATED, newSize, newAccountCount,
                    List.of(), triggeringEventId, triggeringReceivedAt, emittedAt));
        }

        if (priorClusters.size() == 1) {
            ManagedCluster existing = priorClusters.values().iterator().next();
            boolean changed = existing.size != newSize || existing.accountCount != newAccountCount;
            existing.root = finalRoot;
            existing.size = newSize;
            existing.accountCount = newAccountCount;
            if (occurredAt.isAfter(existing.updatedAt)) {
                existing.updatedAt = occurredAt;
            }
            clusterIdByRoot.put(finalRoot, existing.clusterId);
            if (!changed) {
                return List.of();
            }
            return List.of(buildClusterChanged(
                    existing.clusterId, ChangeType.GREW, newSize, newAccountCount,
                    List.of(), triggeringEventId, triggeringReceivedAt, emittedAt));
        }

        // Merge >= 2 previously distinct clusters: largest accountCount survives (deterministic tie-break).
        ManagedCluster survivor = priorClusters.values().stream()
                .min(Comparator.<ManagedCluster>comparingInt(c -> -c.accountCount)
                        .thenComparingInt(c -> -c.size)
                        .thenComparing(c -> c.clusterId))
                .orElseThrow();

        List<String> absorbedIds = new ArrayList<>(priorClusters.size() - 1);
        for (ManagedCluster candidate : priorClusters.values()) {
            if (!candidate.clusterId.equals(survivor.clusterId)) {
                absorbedIds.add(candidate.clusterId);
                clustersById.remove(candidate.clusterId);
            }
        }
        absorbedIds.sort(Comparator.naturalOrder());

        survivor.root = finalRoot;
        survivor.size = newSize;
        survivor.accountCount = newAccountCount;
        if (occurredAt.isAfter(survivor.updatedAt)) {
            survivor.updatedAt = occurredAt;
        }
        clusterIdByRoot.put(finalRoot, survivor.clusterId);

        return List.of(buildClusterChanged(
                survivor.clusterId, ChangeType.MERGED, newSize, newAccountCount,
                absorbedIds, triggeringEventId, triggeringReceivedAt, emittedAt));
    }

    private void collectPriorCluster(
            EntityId endpoint,
            Set<EntityId> priorRoots,
            Map<String, ManagedCluster> priorClusters
    ) {
        EntityId root = unionFind.find(endpoint);
        priorRoots.add(root);
        String cid = clusterIdByRoot.get(root);
        if (cid != null) {
            ManagedCluster mc = clustersById.get(cid);
            if (mc != null) {
                priorClusters.put(cid, mc);
            }
        }
    }

    @Override
    public RebuildResult rebuild(Instant referenceTime) {
        Objects.requireNonNull(referenceTime, "referenceTime");
        if (maxEventTimeSeen == null || referenceTime.isAfter(maxEventTimeSeen)) {
            maxEventTimeSeen = referenceTime;
        }
        Instant cutoff = referenceTime.minus(config.edgeExpiryWindow());

        List<OldClusterSnapshot> oldClusters = snapshotCurrentClusters();

        // 1. Prune expired edges
        int prunedEdges = 0;
        var edgeIter = edges.entrySet().iterator();
        while (edgeIter.hasNext()) {
            MutableEdge edge = edgeIter.next().getValue();
            if (edge.lastSeen.isBefore(cutoff)) {
                edgeIter.remove();
                removeAdjacency(edge.key.account(), edge.key);
                removeAdjacency(edge.key.identifier(), edge.key);
                prunedEdges++;
            }
        }

        // 2. Prune expired nodes
        int prunedNodes = 0;
        var nodeIter = nodes.entrySet().iterator();
        while (nodeIter.hasNext()) {
            MutableNode node = nodeIter.next().getValue();
            if (node.lastSeen.isBefore(cutoff)) {
                nodeIter.remove();
                adjacency.remove(node.id);
                prunedNodes++;
            }
        }

        // 3. Recompute active degrees, accountCount, and supernode flags
        accountCount = 0;
        supernodeCount = 0;
        for (MutableNode node : nodes.values()) {
            Set<EdgeKey> adj = adjacency.get(node.id);
            node.degree = adj == null ? 0 : adj.size();
            if (node.id.isAccount()) {
                accountCount++;
                node.supernode = false;
            } else {
                node.supernode = weightCalculator.isSupernode(node.id.type(), node.degree);
                if (node.supernode) {
                    supernodeCount++;
                }
            }
        }

        // 4. Rebuild union-find over active strong edges
        unionFind.clear();
        for (EntityId id : nodes.keySet()) {
            unionFind.add(id);
        }
        for (MutableEdge edge : edges.values()) {
            GraphEdge view = toGraphEdge(edge);
            if (view.strength().mergesClusters()) {
                unionFind.union(edge.key.account(), edge.key.identifier());
            }
        }

        // 5. Extract new multi-account components in deterministic root order
        List<NewComponent> newComponents = extractNewComponents();

        // 6. Diff old clusters vs new components and update cluster maps
        List<ClusterChanged> changes = reconcileRebuiltClusters(oldClusters, newComponents, referenceTime);

        if (prunedEdges > 0 || prunedNodes > 0 || !changes.isEmpty()) {
            graphVersion++;
            // Stamp final graphVersion onto emitted rebuild events
            List<ClusterChanged> versioned = new ArrayList<>(changes.size());
            for (int i = 0; i < changes.size(); i++) {
                ClusterChanged c = changes.get(i);
                versioned.add(new ClusterChanged(
                        ClusterChanged.CURRENT_VERSION,
                        "cc_" + c.clusterId() + "_v" + graphVersion + "_" + i,
                        c.clusterId(),
                        c.changeType(),
                        c.size(),
                        c.accountCount(),
                        c.relatedClusterIds(),
                        null,
                        null,
                        graphVersion,
                        referenceTime
                ));
            }
            changes = versioned;
        }

        return new RebuildResult(
                referenceTime, prunedEdges, prunedNodes, clustersById.size(), graphVersion, changes);
    }

    private List<OldClusterSnapshot> snapshotCurrentClusters() {
        List<OldClusterSnapshot> list = new ArrayList<>(clustersById.size());
        for (ManagedCluster mc : clustersById.values()) {
            Set<EntityId> members = unionFind.membersOf(mc.root);
            Set<String> accounts = extractAccounts(members);
            list.add(new OldClusterSnapshot(mc.clusterId, members, accounts, mc.createdAt, mc.updatedAt));
        }
        list.sort(Comparator.comparing(OldClusterSnapshot::clusterId));
        return list;
    }

    private List<NewComponent> extractNewComponents() {
        List<NewComponent> comps = new ArrayList<>();
        for (Map.Entry<EntityId, Set<EntityId>> entry : unionFind.allComponents().entrySet()) {
            Set<EntityId> members = entry.getValue();
            Set<String> accounts = extractAccounts(members);
            if (accounts.size() >= config.minAccountsForCluster()) {
                comps.add(new NewComponent(entry.getKey(), members, accounts));
            }
        }
        comps.sort(Comparator.comparing(NewComponent::root));
        return comps;
    }

    private List<ClusterChanged> reconcileRebuiltClusters(
            List<OldClusterSnapshot> oldClusters,
            List<NewComponent> newComponents,
            Instant referenceTime
    ) {
        int m = oldClusters.size();
        int k = newComponents.size();

        record OverlapPair(int oldIdx, int newIdx, int overlap) {}

        List<OverlapPair> overlaps = new ArrayList<>();
        List<List<Integer>> newByOld = new ArrayList<>(m);
        for (int i = 0; i < m; i++) {
            newByOld.add(new ArrayList<>());
        }
        List<List<Integer>> oldByNew = new ArrayList<>(k);
        for (int j = 0; j < k; j++) {
            oldByNew.add(new ArrayList<>());
        }

        for (int i = 0; i < m; i++) {
            Set<String> oldAccs = oldClusters.get(i).accounts();
            for (int j = 0; j < k; j++) {
                int shared = countIntersection(oldAccs, newComponents.get(j).accounts());
                if (shared > 0) {
                    overlaps.add(new OverlapPair(i, j, shared));
                    newByOld.get(i).add(j);
                    oldByNew.get(j).add(i);
                }
            }
        }

        overlaps.sort(Comparator.<OverlapPair>comparingInt(p -> -p.overlap)
                .thenComparingInt(p -> -oldClusters.get(p.oldIdx).accounts().size())
                .thenComparing(p -> oldClusters.get(p.oldIdx).clusterId())
                .thenComparing(p -> newComponents.get(p.newIdx).root()));

        int[] primaryNewForOld = new int[m];
        java.util.Arrays.fill(primaryNewForOld, -1);
        int[] primaryOldForNew = new int[k];
        java.util.Arrays.fill(primaryOldForNew, -1);

        for (OverlapPair pair : overlaps) {
            if (primaryNewForOld[pair.oldIdx] == -1 && primaryOldForNew[pair.newIdx] == -1) {
                primaryNewForOld[pair.oldIdx] = pair.newIdx;
                primaryOldForNew[pair.newIdx] = pair.oldIdx;
            }
        }

        String[] assignedId = new String[k];
        Instant[] createdAt = new Instant[k];
        Instant[] updatedAt = new Instant[k];

        for (int j = 0; j < k; j++) {
            int pOld = primaryOldForNew[j];
            if (pOld != -1) {
                OldClusterSnapshot old = oldClusters.get(pOld);
                assignedId[j] = old.clusterId();
                createdAt[j] = old.createdAt();
                updatedAt[j] = old.updatedAt();
            } else {
                assignedId[j] = allocateClusterId();
                createdAt[j] = referenceTime;
                updatedAt[j] = referenceTime;
            }
        }

        clustersById.clear();
        clusterIdByRoot.clear();

        List<ClusterChanged> rawChanges = new ArrayList<>();

        // Emit DISSOLVED for old clusters whose accounts vanished from all multi-account components
        for (int i = 0; i < m; i++) {
            if (newByOld.get(i).isEmpty()) {
                OldClusterSnapshot old = oldClusters.get(i);
                rawChanges.add(placeholderChange(old.clusterId(), ChangeType.DISSOLVED, 0, 0, List.of(), referenceTime));
            }
        }

        // Track which new components already have an event emitted via SPLIT
        boolean[] handledNew = new boolean[k];

        // Emit SPLIT for old clusters that fractured into >= 2 new multi-account components
        for (int i = 0; i < m; i++) {
            List<Integer> targets = newByOld.get(i);
            if (targets.size() >= 2) {
                OldClusterSnapshot old = oldClusters.get(i);
                int primaryNew = primaryNewForOld[i];
                List<String> childIds = new ArrayList<>();
                for (int targetIdx : targets) {
                    if (targetIdx != primaryNew) {
                        childIds.add(assignedId[targetIdx]);
                    }
                }
                childIds.sort(Comparator.naturalOrder());

                if (primaryNew != -1) {
                    NewComponent primaryComp = newComponents.get(primaryNew);
                    updatedAt[primaryNew] = referenceTime;
                    handledNew[primaryNew] = true;
                    rawChanges.add(placeholderChange(
                            old.clusterId(), ChangeType.SPLIT,
                            primaryComp.members().size(), primaryComp.accounts().size(),
                            childIds, referenceTime));
                } else {
                    rawChanges.add(placeholderChange(
                            old.clusterId(), ChangeType.SPLIT, 0, 0, childIds, referenceTime));
                }
            }
        }

        // Handle remaining new components (CREATED, MERGED, UPDATED, or unchanged)
        for (int j = 0; j < k; j++) {
            NewComponent comp = newComponents.get(j);
            String cid = assignedId[j];
            List<Integer> contributors = oldByNew.get(j);

            if (!handledNew[j]) {
                if (primaryOldForNew[j] == -1) {
                    // Either brand-new cluster or a newly split-off child cluster
                    updatedAt[j] = referenceTime;
                    rawChanges.add(placeholderChange(
                            cid, ChangeType.CREATED, comp.members().size(), comp.accounts().size(),
                            List.of(), referenceTime));
                } else if (contributors.size() >= 2) {
                    List<String> absorbed = new ArrayList<>();
                    for (int oldIdx : contributors) {
                        if (oldIdx != primaryOldForNew[j] && primaryNewForOld[oldIdx] == -1) {
                            absorbed.add(oldClusters.get(oldIdx).clusterId());
                        }
                    }
                    absorbed.sort(Comparator.naturalOrder());
                    updatedAt[j] = referenceTime;
                    ChangeType type = absorbed.isEmpty() ? ChangeType.UPDATED : ChangeType.MERGED;
                    rawChanges.add(placeholderChange(
                            cid, type, comp.members().size(), comp.accounts().size(), absorbed, referenceTime));
                } else {
                    OldClusterSnapshot old = oldClusters.get(primaryOldForNew[j]);
                    if (!old.members().equals(comp.members())) {
                        updatedAt[j] = referenceTime;
                        rawChanges.add(placeholderChange(
                                cid, ChangeType.UPDATED, comp.members().size(), comp.accounts().size(),
                                List.of(), referenceTime));
                    }
                }
            }

            ManagedCluster managed = new ManagedCluster(
                    cid, comp.root(), comp.members().size(), comp.accounts().size(), createdAt[j], updatedAt[j]);
            clustersById.put(cid, managed);
            clusterIdByRoot.put(comp.root(), cid);
        }

        return rawChanges;
    }

    @Override
    public Optional<GraphNode> findNode(EntityId id) {
        MutableNode node = nodes.get(id);
        return node == null ? Optional.empty() : Optional.of(node.toRecord());
    }

    @Override
    public Optional<GraphEdge> findEdge(EdgeKey key) {
        MutableEdge edge = edges.get(key);
        return edge == null ? Optional.empty() : Optional.of(toGraphEdge(edge));
    }

    @Override
    public List<GraphEdge> edgesOf(EntityId id) {
        Set<EdgeKey> keys = adjacency.get(id);
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        Instant cutoff = maxEventTimeSeen == null
                ? Instant.MIN
                : maxEventTimeSeen.minus(config.edgeExpiryWindow());
        List<GraphEdge> result = new ArrayList<>(keys.size());
        for (EdgeKey key : keys) {
            MutableEdge edge = edges.get(key);
            if (edge != null && !edge.lastSeen.isBefore(cutoff)) {
                result.add(toGraphEdge(edge));
            }
        }
        result.sort(Comparator.comparing(GraphEdge::key));
        return List.copyOf(result);
    }

    @Override
    public Optional<ClusterView> findCluster(String clusterId) {
        ManagedCluster mc = clustersById.get(clusterId);
        return mc == null ? Optional.empty() : Optional.of(toClusterView(mc));
    }

    @Override
    public Optional<ClusterView> findClusterContaining(EntityId member) {
        if (!unionFind.contains(member)) {
            return Optional.empty();
        }
        EntityId root = unionFind.find(member);
        String cid = clusterIdByRoot.get(root);
        return cid == null ? Optional.empty() : findCluster(cid);
    }

    @Override
    public List<ClusterView> allClusters() {
        List<ClusterView> views = new ArrayList<>(clustersById.size());
        for (ManagedCluster mc : clustersById.values()) {
            views.add(toClusterView(mc));
        }
        views.sort(Comparator.comparing(ClusterView::clusterId));
        return List.copyOf(views);
    }

    @Override
    public int nodeCount() {
        return nodes.size();
    }

    @Override
    public int accountCount() {
        return accountCount;
    }

    @Override
    public int edgeCount() {
        return edges.size();
    }

    @Override
    public int supernodeCount() {
        return supernodeCount;
    }

    @Override
    public int clusterCount() {
        return clustersById.size();
    }

    @Override
    public long graphVersion() {
        return graphVersion;
    }

    @Override
    public GraphSnapshot exportSnapshot() {
        List<GraphNode> nodeRecords = nodes.values().stream()
                .map(MutableNode::toRecord)
                .sorted(Comparator.comparing(GraphNode::id))
                .toList();

        List<GraphEdge> edgeRecords = edges.values().stream()
                .map(this::toGraphEdge)
                .sorted(Comparator.comparing(GraphEdge::key))
                .toList();

        List<GraphSnapshot.ClusterRecord> clusterRecords = clustersById.values().stream()
                .map(mc -> new GraphSnapshot.ClusterRecord(
                        mc.clusterId, unionFind.find(mc.root), mc.size, mc.accountCount, mc.createdAt, mc.updatedAt))
                .sorted(Comparator.comparing(GraphSnapshot.ClusterRecord::clusterId))
                .toList();

        return new GraphSnapshot(
                GraphSnapshot.CURRENT_VERSION,
                graphVersion,
                nextClusterSequence,
                maxEventTimeSeen,
                nodeRecords,
                edgeRecords,
                unionFind.exportParents(),
                clusterRecords,
                seenEventIds.snapshot()
        );
    }

    @Override
    public void restoreSnapshot(GraphSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        if (snapshot.schemaVersion() != GraphSnapshot.CURRENT_VERSION) {
            throw new IllegalArgumentException("Unsupported GraphSnapshot schema version: " + snapshot.schemaVersion());
        }

        nodes.clear();
        edges.clear();
        adjacency.clear();
        clustersById.clear();
        clusterIdByRoot.clear();
        accountCount = 0;
        supernodeCount = 0;

        this.graphVersion = snapshot.graphVersion();
        this.nextClusterSequence = snapshot.nextClusterSequence();
        this.maxEventTimeSeen = snapshot.maxEventTimeSeen();

        for (GraphNode n : snapshot.nodes()) {
            MutableNode mn = new MutableNode(n.id(), n.firstSeen(), n.lastSeen());
            mn.degree = n.degree();
            mn.supernode = n.supernode();
            nodes.put(n.id(), mn);
            if (n.id().isAccount()) {
                accountCount++;
            } else if (n.supernode()) {
                supernodeCount++;
            }
        }

        for (GraphEdge e : snapshot.edges()) {
            MutableEdge me = new MutableEdge(e.key(), e.firstSeen(), e.lastSeen(), e.count());
            edges.put(e.key(), me);
            adjacency.computeIfAbsent(e.key().account(), k -> new LinkedHashSet<>()).add(e.key());
            adjacency.computeIfAbsent(e.key().identifier(), k -> new LinkedHashSet<>()).add(e.key());
        }

        unionFind.restoreFromParents(snapshot.unionFindParents());

        for (GraphSnapshot.ClusterRecord cr : snapshot.clusters()) {
            EntityId canonicalRoot = unionFind.find(cr.root());
            ManagedCluster mc = new ManagedCluster(
                    cr.clusterId(), canonicalRoot, cr.size(), cr.accountCount(), cr.createdAt(), cr.updatedAt());
            clustersById.put(cr.clusterId(), mc);
            clusterIdByRoot.put(canonicalRoot, cr.clusterId());
        }

        seenEventIds.loadAll(snapshot.recentEventIds());
    }

    // ---- Internal helpers ----

    private MutableNode upsertNode(EntityId id, Instant occurredAt) {
        MutableNode existing = nodes.get(id);
        if (existing == null) {
            MutableNode created = new MutableNode(id, occurredAt, occurredAt);
            nodes.put(id, created);
            if (id.isAccount()) {
                accountCount++;
            }
            return created;
        }
        if (occurredAt.isBefore(existing.firstSeen)) {
            existing.firstSeen = occurredAt;
        }
        if (occurredAt.isAfter(existing.lastSeen)) {
            existing.lastSeen = occurredAt;
        }
        return existing;
    }

    private MutableEdge upsertEdge(
            EdgeKey key,
            Instant occurredAt,
            MutableNode accountNode,
            MutableNode identifierNode
    ) {
        MutableEdge existing = edges.get(key);
        if (existing == null) {
            MutableEdge created = new MutableEdge(key, occurredAt, occurredAt, 1L);
            edges.put(key, created);
            adjacency.computeIfAbsent(key.account(), k -> new LinkedHashSet<>()).add(key);
            adjacency.computeIfAbsent(key.identifier(), k -> new LinkedHashSet<>()).add(key);

            accountNode.degree = adjacency.get(key.account()).size();
            identifierNode.degree = adjacency.get(key.identifier()).size();
            if (!identifierNode.supernode
                    && weightCalculator.isSupernode(identifierNode.id.type(), identifierNode.degree)) {
                identifierNode.supernode = true;
                supernodeCount++;
            }
            return created;
        }

        if (occurredAt.isBefore(existing.firstSeen)) {
            existing.firstSeen = occurredAt;
        }
        if (occurredAt.isAfter(existing.lastSeen)) {
            existing.lastSeen = occurredAt;
        }
        existing.count++;
        return existing;
    }

    private void removeAdjacency(EntityId nodeId, EdgeKey edgeKey) {
        Set<EdgeKey> set = adjacency.get(nodeId);
        if (set != null) {
            set.remove(edgeKey);
        }
    }

    private GraphEdge toGraphEdge(MutableEdge edge) {
        MutableNode idNode = nodes.get(edge.key.identifier());
        int idDegree = idNode == null ? 1 : idNode.degree;
        double weight = weightCalculator.computeWeight(edge.key.identifier().type(), idDegree, accountCount);
        EdgeStrength strength = (idNode != null && idNode.supernode)
                ? EdgeStrength.SUPPORTING
                : weightCalculator.classify(edge.key.identifier().type(), idDegree, weight);
        return new GraphEdge(edge.key, edge.firstSeen, edge.lastSeen, edge.count, weight, strength);
    }

    private ClusterView toClusterView(ManagedCluster mc) {
        EntityId root = unionFind.find(mc.root);
        Set<EntityId> members = new TreeSet<>(unionFind.membersOf(root));
        Set<String> accIds = new TreeSet<>();
        Set<EdgeKey> clusterEdgeKeys = new TreeSet<>();

        Instant cutoff = maxEventTimeSeen == null
                ? Instant.MIN
                : maxEventTimeSeen.minus(config.edgeExpiryWindow());

        for (EntityId member : members) {
            if (member.isAccount()) {
                accIds.add(member.value());
                // Include all active edges of cluster accounts (both STRONG and SUPPORTING context)
                for (EdgeKey key : adjacency.getOrDefault(member, Set.of())) {
                    MutableEdge e = edges.get(key);
                    if (e != null && !e.lastSeen.isBefore(cutoff)) {
                        clusterEdgeKeys.add(key);
                    }
                }
            }
        }

        List<GraphEdge> clusterEdges = new ArrayList<>(clusterEdgeKeys.size());
        for (EdgeKey key : clusterEdgeKeys) {
            MutableEdge e = edges.get(key);
            if (e != null) {
                clusterEdges.add(toGraphEdge(e));
            }
        }

        return new ClusterView(mc.clusterId, members, accIds, clusterEdges, mc.createdAt, mc.updatedAt);
    }

    private String allocateClusterId() {
        return String.format("cl_%06d", nextClusterSequence++);
    }

    private ClusterChanged buildClusterChanged(
            String clusterId,
            ChangeType changeType,
            int size,
            int accCount,
            List<String> relatedIds,
            String triggeringEventId,
            Instant triggeringReceivedAt,
            Instant emittedAt
    ) {
        return new ClusterChanged(
                ClusterChanged.CURRENT_VERSION,
                "cc_" + clusterId + "_v" + graphVersion,
                clusterId,
                changeType,
                size,
                accCount,
                relatedIds,
                triggeringEventId,
                triggeringReceivedAt,
                graphVersion,
                emittedAt
        );
    }

    private static ClusterChanged placeholderChange(
            String clusterId,
            ChangeType changeType,
            int size,
            int accCount,
            List<String> relatedIds,
            Instant emittedAt
    ) {
        return new ClusterChanged(
                ClusterChanged.CURRENT_VERSION,
                "pending",
                clusterId,
                changeType,
                size,
                accCount,
                relatedIds,
                null,
                null,
                0L,
                emittedAt
        );
    }

    private static int countAccounts(Set<EntityId> members) {
        int c = 0;
        for (EntityId id : members) {
            if (id.isAccount()) {
                c++;
            }
        }
        return c;
    }

    private static Set<String> extractAccounts(Set<EntityId> members) {
        Set<String> set = new TreeSet<>();
        for (EntityId id : members) {
            if (id.isAccount()) {
                set.add(id.value());
            }
        }
        return set;
    }

    private static int countIntersection(Set<String> a, Set<String> b) {
        Set<String> smaller = a.size() <= b.size() ? a : b;
        Set<String> larger = a.size() <= b.size() ? b : a;
        int count = 0;
        for (String item : smaller) {
            if (larger.contains(item)) {
                count++;
            }
        }
        return count;
    }

    // ---- Internal mutable state holders ----

    private static final class MutableNode {
        final EntityId id;
        Instant firstSeen;
        Instant lastSeen;
        int degree;
        boolean supernode;

        MutableNode(EntityId id, Instant firstSeen, Instant lastSeen) {
            this.id = id;
            this.firstSeen = firstSeen;
            this.lastSeen = lastSeen;
        }

        GraphNode toRecord() {
            return new GraphNode(id, firstSeen, lastSeen, degree, supernode);
        }
    }

    private static final class MutableEdge {
        final EdgeKey key;
        Instant firstSeen;
        Instant lastSeen;
        long count;

        MutableEdge(EdgeKey key, Instant firstSeen, Instant lastSeen, long count) {
            this.key = key;
            this.firstSeen = firstSeen;
            this.lastSeen = lastSeen;
            this.count = count;
        }
    }

    private static final class ManagedCluster {
        final String clusterId;
        EntityId root;
        int size;
        int accountCount;
        final Instant createdAt;
        Instant updatedAt;

        ManagedCluster(
                String clusterId,
                EntityId root,
                int size,
                int accountCount,
                Instant createdAt,
                Instant updatedAt
        ) {
            this.clusterId = clusterId;
            this.root = root;
            this.size = size;
            this.accountCount = accountCount;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
        }
    }

    private record OldClusterSnapshot(
            String clusterId,
            Set<EntityId> members,
            Set<String> accounts,
            Instant createdAt,
            Instant updatedAt
    ) {}

    private record NewComponent(
            EntityId root,
            Set<EntityId> members,
            Set<String> accounts
    ) {}
}


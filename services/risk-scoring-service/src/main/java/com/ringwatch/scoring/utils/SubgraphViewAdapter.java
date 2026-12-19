package com.ringwatch.scoring.utils;

import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.model.EdgeKey;
import com.ringwatch.graphcore.model.EntityId;
import com.ringwatch.graphcore.model.GraphEdge;
import com.ringwatch.graphcore.model.GraphNode;
import com.ringwatch.graphcore.model.GraphSnapshot;
import com.ringwatch.graphcore.response.EventApplyResult;
import com.ringwatch.graphcore.response.RebuildResult;
import com.ringwatch.graphcore.service.FraudGraphEngine;
import com.ringwatch.scoring.response.GraphSubgraphPayload;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Lightweight read-only {@link FraudGraphEngine} adapter backed by a {@link GraphSubgraphPayload}
 * so {@link com.ringwatch.graphcore.service.impl.BoundedRiskPropagator} can run its exact
 * depth-bounded, supernode-aware wave relaxation on subgraph data fetched from Graph Builder.
 */
public final class SubgraphViewAdapter implements FraudGraphEngine {

    private final GraphConfig config = GraphConfig.defaults();
    private final Map<EntityId, GraphNode> nodes = new LinkedHashMap<>();
    private final Map<EdgeKey, GraphEdge> edges = new LinkedHashMap<>();
    private final Map<EntityId, List<GraphEdge>> adjacency = new HashMap<>();

    public static SubgraphViewAdapter fromSubgraph(GraphSubgraphPayload subgraph, Set<EntityId> extraSeeds) {
        SubgraphViewAdapter adapter = new SubgraphViewAdapter();
        Instant now = Instant.now();

        if (subgraph != null) {
            if (subgraph.nodes() != null) {
                for (GraphSubgraphPayload.SubgraphNode n : subgraph.nodes()) {
                    EntityId id = EntityId.parse(n.id());
                    Instant firstSeen = n.firstSeen() != null ? n.firstSeen() : now;
                    Instant lastSeen = n.lastSeen() != null ? n.lastSeen() : firstSeen;
                    adapter.nodes.put(id, new GraphNode(id, firstSeen, lastSeen, Math.max(0, n.degree()), n.supernode()));
                }
            }
            if (subgraph.edges() != null) {
                for (GraphSubgraphPayload.SubgraphEdge e : subgraph.edges()) {
                    EntityId source = EntityId.parse(e.source());
                    EntityId target = EntityId.parse(e.target());
                    EntityId account = source.isAccount() ? source : target;
                    EntityId identifier = source.isAccount() ? target : source;
                    Instant firstSeen = e.firstSeen() != null ? e.firstSeen() : now;
                    Instant lastSeen = e.lastSeen() != null ? e.lastSeen() : firstSeen;
                    EdgeKey key = new EdgeKey(account, identifier);
                    GraphEdge edge = new GraphEdge(
                            key,
                            firstSeen,
                            lastSeen,
                            Math.max(1L, e.count()),
                            Math.max(0.0, e.weight()),
                            e.strength()
                    );
                    adapter.edges.put(key, edge);
                    adapter.adjacency.computeIfAbsent(account, k -> new ArrayList<>()).add(edge);
                    adapter.adjacency.computeIfAbsent(identifier, k -> new ArrayList<>()).add(edge);
                }
            }
        }

        if (extraSeeds != null) {
            for (EntityId seed : extraSeeds) {
                adapter.nodes.computeIfAbsent(seed, id -> new GraphNode(id, now, now, 1, false));
            }
        }

        for (List<GraphEdge> list : adapter.adjacency.values()) {
            list.sort(Comparator.comparing(GraphEdge::key));
        }

        return adapter;
    }

    @Override
    public GraphConfig config() {
        return config;
    }

    @Override
    public Optional<GraphNode> findNode(EntityId id) {
        return Optional.ofNullable(nodes.get(id));
    }

    @Override
    public Optional<GraphEdge> findEdge(EdgeKey key) {
        return Optional.ofNullable(edges.get(key));
    }

    @Override
    public List<GraphEdge> edgesOf(EntityId id) {
        List<GraphEdge> list = adjacency.get(id);
        return list == null ? List.of() : List.copyOf(list);
    }

    @Override
    public EventApplyResult applyEvent(EventAccepted event) {
        throw new UnsupportedOperationException("Read-only subgraph view");
    }

    @Override
    public RebuildResult rebuild(Instant referenceTime) {
        throw new UnsupportedOperationException("Read-only subgraph view");
    }

    @Override
    public Optional<ClusterView> findCluster(String clusterId) {
        return Optional.empty();
    }

    @Override
    public Optional<ClusterView> findClusterContaining(EntityId member) {
        return Optional.empty();
    }

    @Override
    public List<ClusterView> allClusters() {
        return List.of();
    }

    @Override
    public int nodeCount() {
        return nodes.size();
    }

    @Override
    public int accountCount() {
        return (int) nodes.keySet().stream().filter(EntityId::isAccount).count();
    }

    @Override
    public int edgeCount() {
        return edges.size();
    }

    @Override
    public int supernodeCount() {
        return (int) nodes.values().stream().filter(GraphNode::supernode).count();
    }

    @Override
    public int clusterCount() {
        return 1;
    }

    @Override
    public long graphVersion() {
        return 1L;
    }

    @Override
    public GraphSnapshot exportSnapshot() {
        throw new UnsupportedOperationException("Read-only subgraph view");
    }

    @Override
    public void restoreSnapshot(GraphSnapshot snapshot) {
        throw new UnsupportedOperationException("Read-only subgraph view");
    }
}


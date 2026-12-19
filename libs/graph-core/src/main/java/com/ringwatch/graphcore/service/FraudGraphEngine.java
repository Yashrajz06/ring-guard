package com.ringwatch.graphcore.service;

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

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Single-writer incremental fraud graph and cluster engine (spec §6.2, §8).
 * <p>
 * Not thread-safe by design: the MVP Graph Builder processes a single-partition ordering stream
 * on one active writer (spec §6.2, §24). Callers exposing read endpoints should synchronize or
 * guard access at the service boundary.
 */
public interface FraudGraphEngine {

    GraphConfig config();

    /** Incrementally ingests an accepted event, updating nodes, edges, and union-find clusters. */
    EventApplyResult applyEvent(EventAccepted event);

    /**
     * Recomputes connected components from non-expired strong edges at {@code referenceTime},
     * pruning expired edges/nodes and emitting {@code SPLIT}, {@code UPDATED}, or {@code DISSOLVED}
     * changes where cluster membership diverged (spec §8.3).
     */
    RebuildResult rebuild(Instant referenceTime);

    Optional<GraphNode> findNode(EntityId id);

    Optional<GraphEdge> findEdge(EdgeKey key);

    /** Returns all active edges incident to {@code id}, sorted by {@link EdgeKey}. */
    List<GraphEdge> edgesOf(EntityId id);

    Optional<ClusterView> findCluster(String clusterId);

    Optional<ClusterView> findClusterContaining(EntityId member);

    List<ClusterView> allClusters();

    int nodeCount();

    int accountCount();

    int edgeCount();

    int supernodeCount();

    int clusterCount();

    long graphVersion();

    GraphSnapshot exportSnapshot();

    void restoreSnapshot(GraphSnapshot snapshot);
}


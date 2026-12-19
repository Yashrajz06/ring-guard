package com.ringwatch.graphbuilder.service;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.graphbuilder.response.ClusterDetailResponse;
import com.ringwatch.graphbuilder.response.ClusterSummaryResponse;
import com.ringwatch.graphbuilder.response.EntityNeighborhoodResponse;
import com.ringwatch.graphbuilder.response.GraphStatsResponse;
import com.ringwatch.graphbuilder.response.PageResponse;
import com.ringwatch.graphbuilder.response.RebuildResponse;
import com.ringwatch.graphbuilder.response.SnapshotMetadataResponse;
import com.ringwatch.graphbuilder.response.SubgraphResponse;
import com.ringwatch.graphcore.response.EventApplyResult;

import java.time.Instant;
import java.util.List;

public interface GraphCoordinatorService {

    EventApplyResult processAcceptedEvent(EventAccepted event);

    EventApplyResult processAcceptedEvent(EventAccepted event, long kafkaOffset);

    RebuildResponse triggerRebuild(Instant referenceTime);

    SnapshotMetadataResponse createSnapshot();

    SnapshotMetadataResponse restoreLatestSnapshot();

    List<SnapshotMetadataResponse> listSnapshots();

    boolean hydrateFromDatabase();

    void clearInMemoryState();

    PageResponse<ClusterSummaryResponse> listClusters(int page, int size, Integer minAccounts);

    ClusterDetailResponse getClusterDetail(String clusterId);

    SubgraphResponse getClusterSubgraph(String clusterId, Integer maxNodes);

    EntityNeighborhoodResponse getEntityNeighborhood(EntityType type, String identifier, boolean raw);

    GraphStatsResponse getStats();
}

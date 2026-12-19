package com.ringwatch.graphbuilder.service;

import com.ringwatch.graphbuilder.utils.AccountActivityTracker.AccountActivityView;
import com.ringwatch.graphcore.model.ClusterView;
import com.ringwatch.graphcore.model.GraphSnapshot;
import com.ringwatch.graphcore.response.EventApplyResult;
import com.ringwatch.graphcore.response.RebuildResult;

import java.util.List;
import java.util.Optional;

public interface GraphPersistenceService {

    record HydratedGraphState(
            GraphSnapshot snapshot,
            List<AccountActivityView> accountActivities
    ) {
    }

    void persistIncrementalUpdate(
            EventApplyResult applyResult,
            AccountActivityView accountActivity,
            List<ClusterView> changedActiveClusters
    );

    void persistRebuildState(
            RebuildResult rebuildResult,
            GraphSnapshot snapshot,
            List<ClusterView> activeClusters
    );

    Optional<HydratedGraphState> loadHydrationState();
}


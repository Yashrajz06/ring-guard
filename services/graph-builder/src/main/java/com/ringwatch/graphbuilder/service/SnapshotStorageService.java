package com.ringwatch.graphbuilder.service;

import com.ringwatch.graphbuilder.response.SnapshotMetadataResponse;
import com.ringwatch.graphbuilder.utils.AccountActivityTracker.AccountActivityView;
import com.ringwatch.graphcore.model.GraphSnapshot;

import java.util.List;
import java.util.Optional;

public interface SnapshotStorageService {

    record StoredSnapshotBundle(
            long id,
            String s3Key,
            long kafkaOffset,
            GraphSnapshot snapshot,
            List<AccountActivityView> accountActivities,
            long recoveryDurationMs,
            java.time.Instant createdAt
    ) {
    }

    SnapshotMetadataResponse saveSnapshot(
            GraphSnapshot snapshot,
            List<AccountActivityView> accountActivities,
            long kafkaOffset
    );

    Optional<StoredSnapshotBundle> loadLatestSnapshot();

    List<SnapshotMetadataResponse> listSnapshots();
}


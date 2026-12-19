package com.ringwatch.contracts.event;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Topic {@code rw.clusters.changed}. Produced by Graph Builder, consumed by Risk Scoring. Keyed by {@code clusterId}.
 * <p>
 * Intentionally thin: Risk Scoring fetches full cluster detail from the Graph Builder API when scoring.
 *
 * @param changeType               what happened to the cluster
 * @param size                     member count after the change (accounts + identifiers)
 * @param accountCount             account members after the change
 * @param relatedClusterIds        MERGED: absorbed cluster IDs; SPLIT: resulting cluster IDs; else empty
 * @param triggeringEventId        the {@code rw.events.accepted} event that caused the change (null for rebuilds)
 * @param triggeringEventReceivedAt ingestion time of that event; used to measure event-to-alert latency
 * @param graphVersion             monotonically increasing Graph Builder state version; lets consumers drop stale updates
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ClusterChanged(
        int schemaVersion,
        String eventId,
        String clusterId,
        ChangeType changeType,
        int size,
        int accountCount,
        List<String> relatedClusterIds,
        String triggeringEventId,
        Instant triggeringEventReceivedAt,
        long graphVersion,
        Instant emittedAt
) implements VersionedEvent {

    public static final int CURRENT_VERSION = 1;

    public enum ChangeType {
        CREATED,
        GREW,
        MERGED,
        /** Emitted by the periodic rebuild when expired edges disconnect a cluster (spec §8.3). */
        SPLIT,
        /** Emitted by the periodic rebuild when membership changed without a split. */
        UPDATED,
        DISSOLVED
    }

    public ClusterChanged {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(clusterId, "clusterId");
        Objects.requireNonNull(changeType, "changeType");
        relatedClusterIds = relatedClusterIds == null ? List.of() : List.copyOf(relatedClusterIds);
    }
}


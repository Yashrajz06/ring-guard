package com.ringwatch.graphcore.response;

import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.graphcore.model.GraphEdge;
import com.ringwatch.graphcore.model.GraphNode;

import java.util.List;
import java.util.Objects;

/**
 * Outcome of applying a single {@link com.ringwatch.contracts.event.EventAccepted} to the graph engine.
 *
 * @param eventId        processed event ID
 * @param duplicate      {@code true} if the event ID was already in the recent-event dedupe set (no-op)
 * @param late           {@code true} if {@code occurredAt} fell behind watermark minus {@code allowedLatenessWindow}
 * @param graphVersion   monotonic graph state version after applying this event
 * @param touchedNodes   updated states of the account and identifier nodes referenced by the event
 * @param updatedEdges   updated states of edges created or refreshed by the event
 * @param clusterChanges cluster lifecycle transitions to publish to {@code rw.clusters.changed}
 */
public record EventApplyResult(
        String eventId,
        boolean duplicate,
        boolean late,
        long graphVersion,
        List<GraphNode> touchedNodes,
        List<GraphEdge> updatedEdges,
        List<ClusterChanged> clusterChanges
) {
    public EventApplyResult {
        Objects.requireNonNull(eventId, "eventId");
        touchedNodes = touchedNodes == null ? List.of() : List.copyOf(touchedNodes);
        updatedEdges = updatedEdges == null ? List.of() : List.copyOf(updatedEdges);
        clusterChanges = clusterChanges == null ? List.of() : List.copyOf(clusterChanges);
    }
}


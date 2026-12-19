package com.ringwatch.contracts.event;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Topic {@code rw.alerts.raised}. Produced by Risk Scoring when a cluster score crosses the threshold;
 * consumed by Case Service. Keyed by {@code clusterId}.
 *
 * @param topReasons ranked explanation (spec §8.6); full explanation is served by Risk Scoring's API
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AlertRaised(
        int schemaVersion,
        String eventId,
        String clusterId,
        double score,
        double threshold,
        int accountCount,
        List<Reason> topReasons,
        String triggeringEventId,
        Instant triggeringEventReceivedAt,
        Instant scoredAt
) implements VersionedEvent {

    public static final int CURRENT_VERSION = 1;

    /**
     * One ranked reason, e.g. code {@code SHARED_DEVICES},
     * description "12 accounts share 2 devices", contribution {@code 0.31}.
     */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Reason(String code, String description, double contribution) {
    }

    public AlertRaised {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(clusterId, "clusterId");
        topReasons = topReasons == null ? List.of() : List.copyOf(topReasons);
    }
}


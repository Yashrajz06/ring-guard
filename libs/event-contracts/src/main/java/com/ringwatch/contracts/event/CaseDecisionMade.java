package com.ringwatch.contracts.event;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.Decision;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Topic {@code rw.cases.decisions}. Produced by Case Service, consumed by Risk Scoring for
 * feedback-driven risk propagation (spec §8.5).
 *
 * @param entityIds graph entity IDs the decision applies to (seeds for propagation on CONFIRMED_FRAUD)
 * @param reasonCodes reason codes of the originating alert (used to down-weight patterns on DISMISSED)
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CaseDecisionMade(
        int schemaVersion,
        String eventId,
        String caseId,
        String alertId,
        String clusterId,
        Decision decision,
        String analystId,
        List<String> entityIds,
        List<String> reasonCodes,
        Instant decidedAt
) implements VersionedEvent {

    public static final int CURRENT_VERSION = 1;

    public CaseDecisionMade {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(decision, "decision");
        entityIds = entityIds == null ? List.of() : List.copyOf(entityIds);
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
    }
}


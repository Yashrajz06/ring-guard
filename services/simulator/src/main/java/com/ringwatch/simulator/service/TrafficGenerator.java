package com.ringwatch.simulator.service;

import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.simulator.domain.FraudPattern;
import com.ringwatch.simulator.domain.HardNegativeType;
import com.ringwatch.simulator.request.StartScenarioRequest;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Pure seeded traffic generator producing labeled synthetic event streams (spec §11).
 */
public interface TrafficGenerator {

    GeneratedScenarioPlan generatePlan(
            String scenarioId,
            long seed,
            StartScenarioRequest request,
            Instant defaultBaseTime
    );

    record GeneratedScenarioPlan(
            List<IngestEventRequest> events,
            List<GeneratedRing> rings,
            List<GeneratedHardNegative> hardNegatives
    ) {}

    record GeneratedRing(
            String ringId,
            FraudPattern pattern,
            List<String> accountIds,
            Map<String, List<String>> sharedIdentifiers,
            String completionEventId,
            Instant injectedAt,
            Instant patternCompletedAt
    ) {}

    record GeneratedHardNegative(
            String groupId,
            HardNegativeType negativeType,
            List<String> accountIds,
            Map<String, List<String>> sharedIdentifiers,
            Instant createdAt
    ) {}
}


package com.ringwatch.simulator.service;

import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.simulator.domain.DeliveryMode;
import com.ringwatch.simulator.domain.FraudPattern;
import com.ringwatch.simulator.domain.HardNegativeType;
import com.ringwatch.simulator.request.StartScenarioRequest;
import com.ringwatch.simulator.request.StartScenarioRequest.RingSpec;
import com.ringwatch.simulator.service.TrafficGenerator.GeneratedRing;
import com.ringwatch.simulator.service.TrafficGenerator.GeneratedScenarioPlan;
import com.ringwatch.simulator.service.impl.DeterministicTrafficGenerator;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DeterministicTrafficGeneratorTest {

    private static final Instant BASE_TIME = Instant.parse("2026-11-06T14:00:00Z");

    private final DeterministicTrafficGenerator generator = new DeterministicTrafficGenerator();

    @Test
    void isBitForBitDeterministicGivenSameSeedAndConfig() {
        StartScenarioRequest request = new StartScenarioRequest(
                42L, 30, 2, 60, 15, 1, 2, 45, 100, DeliveryMode.DRY_RUN, BASE_TIME,
                List.of(
                        new RingSpec(FraudPattern.ACCOUNT_FARM, 20, 3, 2),
                        new RingSpec(FraudPattern.CARD_TESTING, 8, 2, 6)
                )
        );

        GeneratedScenarioPlan run1 = generator.generatePlan("scen_fixed01", 42L, request, BASE_TIME);
        GeneratedScenarioPlan run2 = generator.generatePlan("scen_fixed01", 42L, request, BASE_TIME);
        GeneratedScenarioPlan differentSeed = generator.generatePlan("scen_fixed01", 99L, request, BASE_TIME);

        assertThat(run2).isEqualTo(run1);
        assertThat(differentSeed.events()).isNotEqualTo(run1.events());
    }

    @Test
    void supportsAllFourFraudPatternsAndFiveHardNegativeTypesWithValidPayloads() {
        StartScenarioRequest request = new StartScenarioRequest(
                7L, 15, 2, 55, 10, 1, 2, 60, 50, DeliveryMode.DRY_RUN, BASE_TIME,
                List.of(
                        new RingSpec(FraudPattern.ACCOUNT_FARM, 12, 2, 2),
                        new RingSpec(FraudPattern.CARD_TESTING, 6, 2, 5),
                        new RingSpec(FraudPattern.MULE_NETWORK, 8, 2, 2),
                        new RingSpec(FraudPattern.SLOW_BURN_RING, 10, 2, 2)
                )
        );

        GeneratedScenarioPlan plan = generator.generatePlan("scen_all", 7L, request, BASE_TIME);

        assertThat(plan.rings()).hasSize(4)
                .extracting(GeneratedRing::pattern)
                .containsExactly(
                        FraudPattern.ACCOUNT_FARM,
                        FraudPattern.CARD_TESTING,
                        FraudPattern.MULE_NETWORK,
                        FraudPattern.SLOW_BURN_RING
                );

        assertThat(plan.hardNegatives())
                .extracting(TrafficGenerator.GeneratedHardNegative::negativeType)
                .contains(
                        HardNegativeType.FAMILY_SHARED,
                        HardNegativeType.CAMPUS_WIFI,
                        HardNegativeType.OFFICE_WIFI,
                        HardNegativeType.SHARED_HOUSEHOLD_PHONE,
                        HardNegativeType.DEVICE_REPLACEMENT
                );

        // Verify chronological ordering, unique eventIds, valid relatedEventId references, and Bean Validation
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            Set<String> seenEventIds = new HashSet<>();
            Instant prevTime = Instant.MIN;

            for (IngestEventRequest event : plan.events()) {
                assertThat(validator.validate(event)).isEmpty();
                assertThat(seenEventIds.add(event.eventId())).isTrue();
                assertThat(event.occurredAt()).isAfterOrEqualTo(prevTime);
                prevTime = event.occurredAt();

                if (event.type() == EventType.CHARGEBACK_REPORTED) {
                    assertThat(event.relatedEventId()).isIn(seenEventIds);
                }
            }

            // Every ring's completionEventId exists in the generated stream
            for (GeneratedRing ring : plan.rings()) {
                assertThat(seenEventIds).contains(ring.completionEventId());
                assertThat(ring.patternCompletedAt()).isAfterOrEqualTo(ring.injectedAt());
            }
        }
    }
}


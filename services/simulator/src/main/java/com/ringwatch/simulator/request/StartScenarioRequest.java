package com.ringwatch.simulator.request;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.simulator.domain.DeliveryMode;
import com.ringwatch.simulator.domain.FraudPattern;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/**
 * Request body for {@code POST /v1/sim/scenarios} (spec §10, §11).
 * Every field is optional with sensible defaults so {@code {}} starts a ready-to-demo scenario.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record StartScenarioRequest(
        Long seed,
        @Min(0) @Max(50_000) Integer normalAccountCount,
        @Min(0) @Max(500) Integer familyCount,
        @Min(0) @Max(2_000) Integer campusWifiUsers,
        @Min(0) @Max(500) Integer officeWifiUsers,
        @Min(0) @Max(500) Integer sharedPhoneHouseholds,
        @Min(0) @Max(500) Integer deviceReplacements,
        @Min(1) @Max(10_080) Integer windowMinutes,
        @Min(0) @Max(20_000) Integer eventsPerSecond,
        DeliveryMode deliveryMode,
        Instant baseEventTime,
        @Valid @Size(max = 50) List<RingSpec> rings
) {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record RingSpec(
            @NotNull FraudPattern pattern,
            @Min(2) @Max(500) Integer ringSize,
            @Min(1) @Max(50) Integer sharedDevices,
            @Min(1) @Max(50) Integer sharedCards
    ) {
        public int resolvedRingSize() {
            if (ringSize != null) {
                return ringSize;
            }
            return switch (pattern) {
                case ACCOUNT_FARM -> 25;
                case CARD_TESTING -> 12;
                case MULE_NETWORK -> 10;
                case SLOW_BURN_RING -> 15;
            };
        }

        public int resolvedSharedDevices() {
            return sharedDevices != null ? sharedDevices : 3;
        }

        public int resolvedSharedCards() {
            return sharedCards != null ? sharedCards : (pattern == FraudPattern.CARD_TESTING ? 8 : 2);
        }
    }

    public int resolvedNormalAccountCount() {
        return normalAccountCount != null ? normalAccountCount : 100;
    }

    public int resolvedFamilyCount() {
        return familyCount != null ? familyCount : 4;
    }

    public int resolvedCampusWifiUsers() {
        return campusWifiUsers != null ? campusWifiUsers : 65;
    }

    public int resolvedOfficeWifiUsers() {
        return officeWifiUsers != null ? officeWifiUsers : 25;
    }

    public int resolvedSharedPhoneHouseholds() {
        return sharedPhoneHouseholds != null ? sharedPhoneHouseholds : 2;
    }

    public int resolvedDeviceReplacements() {
        return deviceReplacements != null ? deviceReplacements : 3;
    }

    public int resolvedWindowMinutes() {
        return windowMinutes != null ? windowMinutes : 60;
    }

    public DeliveryMode resolvedDeliveryMode() {
        return deliveryMode != null ? deliveryMode : DeliveryMode.HTTP;
    }

    public List<RingSpec> resolvedRings() {
        if (rings != null && !rings.isEmpty()) {
            return List.copyOf(rings);
        }
        // Default Milestone 1 injection: one 25-account Account Farm sharing 3 devices and 2 cards
        return List.of(new RingSpec(FraudPattern.ACCOUNT_FARM, 25, 3, 2));
    }
}


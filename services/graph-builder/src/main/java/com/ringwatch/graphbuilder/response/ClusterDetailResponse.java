package com.ringwatch.graphbuilder.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EntityType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Full cluster detail returned by {@code GET /v1/clusters/{id}} (spec §8.4, §10).
 * Supplies both the Analyst Console and Risk Scoring Service with topology and
 * per-account behavioral aggregates in a single request.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ClusterDetailResponse(
        String clusterId,
        int size,
        int accountCount,
        List<String> accountIds,
        List<ClusterMemberItem> members,
        int strongEdgeCount,
        int supportingEdgeCount,
        double avgStrongEdgeWeight,
        double avgEdgeWeight,
        int uniqueDeviceCount,
        int sharedDeviceCount,
        int uniqueCardCount,
        int sharedCardCount,
        long totalLogins,
        long totalPayments,
        long totalChargebacks,
        BigDecimal totalPaymentAmount,
        List<AccountActivityItem> accountActivities,
        long graphVersion,
        Instant createdAt,
        Instant updatedAt
) {

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ClusterMemberItem(
            String id,
            EntityType type,
            String value,
            int degree,
            boolean supernode,
            Instant firstSeen,
            Instant lastSeen
    ) {
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record AccountActivityItem(
            String accountId,
            Instant accountCreatedAt,
            Instant firstEventAt,
            Instant lastEventAt,
            long loginCount,
            long paymentCount,
            long chargebackCount,
            BigDecimal totalPaymentAmount
    ) {
    }
}


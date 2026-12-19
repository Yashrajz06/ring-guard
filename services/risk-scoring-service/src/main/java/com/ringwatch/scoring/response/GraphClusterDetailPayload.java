package com.ringwatch.scoring.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EntityType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Client-side representation of Graph Builder's {@code GET /v1/clusters/{id}} payload.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record GraphClusterDetailPayload(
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


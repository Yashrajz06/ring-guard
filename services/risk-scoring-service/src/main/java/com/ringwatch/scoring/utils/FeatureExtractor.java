package com.ringwatch.scoring.utils;

import com.ringwatch.scoring.config.RiskScoringProperties;
import com.ringwatch.scoring.domain.FeatureCode;
import com.ringwatch.scoring.response.ClusterExplanationResponse.RankedReasonItem;
import com.ringwatch.scoring.response.GraphClusterDetailPayload;
import com.ringwatch.scoring.response.GraphClusterDetailPayload.AccountActivityItem;
import com.ringwatch.scoring.response.PatternWeightResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure calculator for the 8 cluster features, squashed weighted score in {@code [0, 1]},
 * and ranked human-readable explanations (spec §8.4, §8.6).
 */
public final class FeatureExtractor {

    public record ComputedClusterScore(
            double score,
            Map<String, Double> features,
            List<RankedReasonItem> rankedReasons
    ) {
    }

    private record RawFeatureSignal(
            FeatureCode code,
            double featureValue,
            String description
    ) {
    }

    public static ComputedClusterScore compute(
            GraphClusterDetailPayload detail,
            Map<String, Double> neighborRisks,
            Map<FeatureCode, PatternWeightResponse> activeWeights,
            RiskScoringProperties props
    ) {
        int accounts = Math.max(1, detail.accountCount());
        double scaleFactor = Math.min(1.0, accounts / 5.0);

        // 1. account_count
        double accountCountFeature = clamp((accounts - 2.0) / 10.0);
        String accountDesc = String.format(Locale.ROOT, "%d connected accounts in cluster", accounts);

        // 2. accounts_per_device
        int devices = detail.uniqueDeviceCount();
        double apd = devices > 0 ? (double) accounts / devices : 0.0;
        double sharedDevicesFeature = devices > 0
                ? clamp(((apd - 1.0) / 4.0) * scaleFactor)
                : 0.0;
        String deviceDesc = devices > 0
                ? String.format(Locale.ROOT, "%d accounts share %d %s (%.1f accounts/device)",
                accounts, devices, devices == 1 ? "device" : "devices", apd)
                : "No device identifiers observed";

        // 3. creation_burst (sliding window of burstWindowMinutes)
        int burstAccounts = maxAccountsInWindow(detail.accountActivities(), props.burstWindowMinutes());
        double burstRatio = burstAccounts <= 1 ? 0.0 : (double) burstAccounts / accounts;
        double burstScale = burstAccounts <= 1 ? 0.0 : Math.min(1.0, (burstAccounts - 1.0) / 4.0);
        double creationBurstFeature = clamp(burstRatio * burstScale);
        String burstDesc = String.format(
                Locale.ROOT,
                "%d of %d accounts created within %d minutes",
                burstAccounts,
                accounts,
                props.burstWindowMinutes()
        );

        // 4. shared_card_ratio
        int uniqueCards = detail.uniqueCardCount();
        int sharedCards = detail.sharedCardCount();
        double cardRatio = uniqueCards > 0 ? (double) sharedCards / uniqueCards : 0.0;
        double sharedCardsFeature = clamp(cardRatio * scaleFactor);
        String cardDesc = uniqueCards > 0
                ? String.format(Locale.ROOT, "%d of %d %s shared across %d accounts",
                sharedCards, uniqueCards, uniqueCards == 1 ? "card" : "cards", accounts)
                : "No payment card identifiers observed";

        // 5. chargeback_rate
        long payments = detail.totalPayments();
        long chargebacks = detail.totalChargebacks();
        double cbRate = payments > 0 ? (double) chargebacks / payments : (chargebacks > 0 ? 1.0 : 0.0);
        double chargebackFeature = clamp(cbRate / 0.08);
        String cbDesc = payments > 0
                ? String.format(Locale.ROOT, "%d chargebacks across %d payments (%.1f%%)",
                chargebacks, payments, cbRate * 100.0)
                : "No payment events recorded";

        // 6. velocity (events per account per hour)
        double activeHours = computeActiveHours(detail);
        long totalEvents = accounts + detail.totalLogins() + payments + chargebacks;
        double txPerAccountPerHour = totalEvents / (accounts * activeHours);
        double velocityFeature = clamp((txPerAccountPerHour / 10.0) * scaleFactor);
        String velocityDesc = String.format(
                Locale.ROOT,
                "%.1f events/account/hour across %d accounts",
                txPerAccountPerHour,
                accounts
        );

        // 7. confirmed_fraud_neighbors
        int riskyEntityCount = 0;
        double maxEntityRisk = 0.0;
        double sumEntityRisk = 0.0;
        if (neighborRisks != null) {
            for (double r : neighborRisks.values()) {
                if (r > 0.0) {
                    riskyEntityCount++;
                    maxEntityRisk = Math.max(maxEntityRisk, r);
                    sumEntityRisk += r;
                }
            }
        }
        double confirmedNeighborsFeature = clamp(Math.max(maxEntityRisk, Math.min(1.0, sumEntityRisk / 2.0)));
        String confirmedDesc = riskyEntityCount > 0
                ? String.format(Locale.ROOT, "%d cluster/neighbor entities linked to confirmed fraud (max risk %.2f)",
                riskyEntityCount, maxEntityRisk)
                : "No confirmed-fraud entities in neighborhood";

        // 8. avg_edge_weight
        double avgStrongWeight = detail.avgStrongEdgeWeight();
        double edgeDensityScale = Math.min(1.0, detail.strongEdgeCount() / 6.0);
        double avgEdgeWeightFeature = clamp((avgStrongWeight / props.weightNormalizationCap()) * edgeDensityScale);
        String edgeWeightDesc = String.format(
                Locale.ROOT,
                "Strong identifier evidence across %d edges (avg IDF weight %.2f)",
                detail.strongEdgeCount(),
                avgStrongWeight
        );

        Map<FeatureCode, RawFeatureSignal> signals = new EnumMap<>(FeatureCode.class);
        signals.put(FeatureCode.ACCOUNT_COUNT, new RawFeatureSignal(FeatureCode.ACCOUNT_COUNT, round4(accountCountFeature), accountDesc));
        signals.put(FeatureCode.SHARED_DEVICES, new RawFeatureSignal(FeatureCode.SHARED_DEVICES, round4(sharedDevicesFeature), deviceDesc));
        signals.put(FeatureCode.CREATION_BURST, new RawFeatureSignal(FeatureCode.CREATION_BURST, round4(creationBurstFeature), burstDesc));
        signals.put(FeatureCode.SHARED_CARDS, new RawFeatureSignal(FeatureCode.SHARED_CARDS, round4(sharedCardsFeature), cardDesc));
        signals.put(FeatureCode.CHARGEBACK_RATE, new RawFeatureSignal(FeatureCode.CHARGEBACK_RATE, round4(chargebackFeature), cbDesc));
        signals.put(FeatureCode.HIGH_VELOCITY, new RawFeatureSignal(FeatureCode.HIGH_VELOCITY, round4(velocityFeature), velocityDesc));
        signals.put(FeatureCode.CONFIRMED_FRAUD_NEIGHBORS, new RawFeatureSignal(FeatureCode.CONFIRMED_FRAUD_NEIGHBORS, round4(confirmedNeighborsFeature), confirmedDesc));
        signals.put(FeatureCode.STRONG_EVIDENCE_WEIGHT, new RawFeatureSignal(FeatureCode.STRONG_EVIDENCE_WEIGHT, round4(avgEdgeWeightFeature), edgeWeightDesc));

        Map<String, Double> featureMap = new LinkedHashMap<>();
        double rawWeightedSum = 0.0;
        Map<FeatureCode, Double> rawContributions = new EnumMap<>(FeatureCode.class);

        for (FeatureCode code : FeatureCode.values()) {
            RawFeatureSignal sig = signals.get(code);
            featureMap.put(code.metricKey(), sig.featureValue());
            PatternWeightResponse w = activeWeights.get(code);
            double effectiveW = w != null ? w.effectiveWeight() : props.weights().forFeature(code);
            double rawContrib = sig.featureValue() * effectiveW;
            rawContributions.put(code, rawContrib);
            rawWeightedSum += rawContrib;
        }

        double squashedScore = rawWeightedSum <= 0.0
                ? 0.0
                : round4(clamp(1.0 - Math.exp(-props.squashingSteepness() * rawWeightedSum)));

        List<RankedReasonItem> reasons = new ArrayList<>(FeatureCode.values().length);
        for (FeatureCode code : FeatureCode.values()) {
            RawFeatureSignal sig = signals.get(code);
            PatternWeightResponse w = activeWeights.get(code);
            double baseW = w != null ? w.baseWeight() : props.weights().forFeature(code);
            double mult = w != null ? w.multiplier() : 1.0;
            double effW = round4(baseW * mult);
            double rawC = rawContributions.getOrDefault(code, 0.0);
            double proportionalContribution = rawWeightedSum > 0.0
                    ? round4(squashedScore * (rawC / rawWeightedSum))
                    : 0.0;

            reasons.add(new RankedReasonItem(
                    code.name(),
                    code.metricKey(),
                    sig.description(),
                    sig.featureValue(),
                    round4(baseW),
                    round4(mult),
                    effW,
                    proportionalContribution
            ));
        }

        reasons.sort(Comparator.comparingDouble(RankedReasonItem::contribution).reversed()
                .thenComparing(RankedReasonItem::code));

        return new ComputedClusterScore(squashedScore, featureMap, List.copyOf(reasons));
    }

    private static int maxAccountsInWindow(List<AccountActivityItem> activities, int windowMinutes) {
        if (activities == null || activities.isEmpty()) {
            return 0;
        }
        List<Instant> createdTimes = activities.stream()
                .map(a -> a.accountCreatedAt() != null ? a.accountCreatedAt() : a.firstEventAt())
                .filter(t -> t != null)
                .sorted()
                .toList();
        if (createdTimes.isEmpty()) {
            return 0;
        }

        Duration window = Duration.ofMinutes(Math.max(1, windowMinutes));
        int maxCount = 1;
        int left = 0;
        for (int right = 0; right < createdTimes.size(); right++) {
            Instant rightTime = createdTimes.get(right);
            while (left < right && Duration.between(createdTimes.get(left), rightTime).compareTo(window) > 0) {
                left++;
            }
            maxCount = Math.max(maxCount, right - left + 1);
        }
        return maxCount;
    }

    private static double computeActiveHours(GraphClusterDetailPayload detail) {
        Instant minTime = detail.createdAt();
        Instant maxTime = detail.updatedAt();
        if (detail.accountActivities() != null) {
            for (AccountActivityItem item : detail.accountActivities()) {
                if (item.firstEventAt() != null && (minTime == null || item.firstEventAt().isBefore(minTime))) {
                    minTime = item.firstEventAt();
                }
                if (item.lastEventAt() != null && (maxTime == null || item.lastEventAt().isAfter(maxTime))) {
                    maxTime = item.lastEventAt();
                }
            }
        }
        if (minTime == null || maxTime == null || !maxTime.isAfter(minTime)) {
            return 0.25;
        }
        double hours = Duration.between(minTime, maxTime).toSeconds() / 3600.0;
        return Math.max(0.25, hours);
    }

    private static double clamp(double v) {
        if (Double.isNaN(v) || v <= 0.0) {
            return 0.0;
        }
        return Math.min(1.0, v);
    }

    private static double round4(double v) {
        return Math.round(v * 10_000.0) / 10_000.0;
    }

    private FeatureExtractor() {
    }
}


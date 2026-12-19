package com.ringwatch.scoring.domain;

/**
 * The 8 transparent cluster scoring features defined in spec §8.4 & §8.6.
 */
public enum FeatureCode {
    ACCOUNT_COUNT("account_count"),
    SHARED_DEVICES("accounts_per_device"),
    CREATION_BURST("creation_burst"),
    SHARED_CARDS("shared_card_ratio"),
    CHARGEBACK_RATE("chargeback_rate"),
    HIGH_VELOCITY("velocity"),
    CONFIRMED_FRAUD_NEIGHBORS("confirmed_fraud_neighbors"),
    STRONG_EVIDENCE_WEIGHT("avg_edge_weight");

    private final String metricKey;

    FeatureCode(String metricKey) {
        this.metricKey = metricKey;
    }

    public String metricKey() {
        return metricKey;
    }
}


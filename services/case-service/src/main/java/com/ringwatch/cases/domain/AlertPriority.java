package com.ringwatch.cases.domain;

public enum AlertPriority {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW;

    public static AlertPriority fromScore(double score) {
        if (score >= 0.90) return CRITICAL;
        if (score >= 0.78) return HIGH;
        if (score >= 0.65) return MEDIUM;
        return LOW;
    }
}


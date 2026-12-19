package com.ringwatch.contracts.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Arrays;

/**
 * Business event types accepted by {@code POST /v1/events}.
 * Wire format is the dotted lowercase code, e.g. {@code "payment.attempted"}.
 */
public enum EventType {
    ACCOUNT_CREATED("account.created"),
    LOGIN_SUCCEEDED("login.succeeded"),
    LOGIN_FAILED("login.failed"),
    PAYMENT_ATTEMPTED("payment.attempted"),
    PAYMENT_SUCCEEDED("payment.succeeded"),
    /** Known bad outcome; feeds the {@code chargeback_rate} cluster feature. */
    CHARGEBACK_REPORTED("chargeback.reported");

    private final String code;

    EventType(String code) {
        this.code = code;
    }

    @JsonValue
    public String code() {
        return code;
    }

    @JsonCreator
    public static EventType fromCode(String code) {
        return Arrays.stream(values())
                .filter(t -> t.code.equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown event type: " + code));
    }
}


package com.ringwatch.simulator.domain;

/**
 * Labeled fraud ring patterns injected by the simulator (spec §11).
 */
public enum FraudPattern {
    /** Many accounts created in a tight burst sharing few devices and cards. */
    ACCOUNT_FARM,
    /** Rapid small payments across a pool of stolen cards. */
    CARD_TESTING,
    /** Chain of linked accounts sharing bridge phones/devices moving funds. */
    MULE_NETWORK,
    /** Ring spread over multiple days to evade creation-burst features. */
    SLOW_BURN_RING
}


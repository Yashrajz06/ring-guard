package com.ringwatch.simulator.domain;

/**
 * Benign identifier-sharing cohorts included to test false-positive resistance (spec §11, §18).
 */
public enum HardNegativeType {
    /** Small household (2–4 members) legitimately sharing a device, card, and home IP. */
    FAMILY_SHARED,
    /** University NAT IP shared by >50 independent students (above supernode cap). */
    CAMPUS_WIFI,
    /** Corporate NAT IP shared by ~20–30 employees (below supernode cap; tests IDF weight). */
    OFFICE_WIFI,
    /** Roommates sharing a household phone number and street address. */
    SHARED_HOUSEHOLD_PHONE,
    /** Legitimate single user replacing an older device with a new device. */
    DEVICE_REPLACEMENT
}


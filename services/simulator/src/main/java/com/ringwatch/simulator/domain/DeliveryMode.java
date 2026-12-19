package com.ringwatch.simulator.domain;

public enum DeliveryMode {
    /** Emits generated events over HTTP POST /v1/events to the Ingestion Service. */
    HTTP,
    /** Generates the full deterministic dataset and persists ground truth without HTTP emission. */
    DRY_RUN
}


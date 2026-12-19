package com.ringwatch.ingestion.service;

/**
 * Relays unpublished transactional outbox rows to Kafka.
 */
public interface OutboxRelayService {

    /** Polls the next batch of pending outbox messages and publishes them to Kafka. */
    int relayNextBatch();
}


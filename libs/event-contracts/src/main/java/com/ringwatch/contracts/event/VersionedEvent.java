package com.ringwatch.contracts.event;

/**
 * Marker for every payload published to Kafka.
 * <p>
 * Rules (spec §5, §7): events are immutable, versioned, and carry a unique {@code eventId}
 * that consumers use for deduplication.
 */
public interface VersionedEvent {

    /** Unique ID of this message; consumers dedupe on it. */
    String eventId();

    /** Schema version of this payload. Bump on breaking changes; consumers reject unknown majors. */
    int schemaVersion();
}


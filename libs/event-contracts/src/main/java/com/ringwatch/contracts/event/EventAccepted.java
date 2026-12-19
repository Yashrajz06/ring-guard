package com.ringwatch.contracts.event;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.model.HashedIdentifier;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Topic {@code rw.events.accepted}. Produced by Ingestion (via outbox), consumed by Graph Builder.
 * <p>
 * Identifiers are already hashed. {@code accountId} stays raw: it is an internal ID (not PII)
 * and is needed to evaluate detection against simulator ground truth.
 *
 * @param correlationId propagated from the HTTP request for tracing (spec §17)
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record EventAccepted(
        int schemaVersion,
        String eventId,
        EventType type,
        Instant occurredAt,
        Instant receivedAt,
        String accountId,
        List<HashedIdentifier> identifiers,
        BigDecimal amount,
        String currency,
        String relatedEventId,
        String correlationId
) implements VersionedEvent {

    public static final int CURRENT_VERSION = 1;

    public EventAccepted {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(accountId, "accountId");
        identifiers = identifiers == null ? List.of() : List.copyOf(identifiers);
    }
}


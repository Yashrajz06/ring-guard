package com.ringwatch.contracts.request;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.domain.EventType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * Body of {@code POST /v1/events} (spec §10). Sent by clients and the Simulator.
 * <p>
 * Contains <strong>raw</strong> identifiers; the Ingestion Service hashes them before
 * persisting or publishing. Keys of {@code identifiers} are lowercase
 * {@link com.ringwatch.contracts.domain.EntityType} names, e.g. {@code device}, {@code card}.
 *
 * @param eventId        client-supplied idempotency key, unique per event
 * @param type           business event type
 * @param occurredAt     event time (used for edge first/last seen, not arrival time)
 * @param accountId      the acting account
 * @param identifiers    identifier type key -> raw value
 * @param amount         optional, payments only
 * @param currency       optional ISO-4217 code, payments only
 * @param relatedEventId optional, e.g. the payment a chargeback refers to
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record IngestEventRequest(
        @NotBlank @Size(max = 128) @Pattern(regexp = "^[A-Za-z0-9_\\-:.]+$") String eventId,
        @NotNull EventType type,
        @NotNull Instant occurredAt,
        @NotBlank @Size(max = 128) String accountId,
        @NotNull @Size(max = 16) Map<@NotBlank String, @NotBlank @Size(max = 512) String> identifiers,
        @PositiveOrZero BigDecimal amount,
        @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @Size(max = 128) String relatedEventId
) {
    public IngestEventRequest {
        identifiers = identifiers == null ? Map.of() : Map.copyOf(identifiers);
    }
}


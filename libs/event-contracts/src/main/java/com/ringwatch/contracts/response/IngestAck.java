package com.ringwatch.contracts.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

/**
 * {@code 202 Accepted} response for {@code POST /v1/events}.
 * A duplicate {@code event_id} returns the <em>original</em> acknowledgment with {@code duplicate = true}.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record IngestAck(String eventId, Instant receivedAt, boolean duplicate) {
}


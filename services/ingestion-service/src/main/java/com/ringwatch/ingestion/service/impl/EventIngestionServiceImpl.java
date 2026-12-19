package com.ringwatch.ingestion.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.model.HashedIdentifier;
import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.contracts.response.IngestAck;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.ingestion.domain.OutboxStatus;
import com.ringwatch.ingestion.exception.IdempotencyMismatchException;
import com.ringwatch.ingestion.model.AcceptedEventEntity;
import com.ringwatch.ingestion.model.OutboxMessageEntity;
import com.ringwatch.ingestion.repository.AcceptedEventRepository;
import com.ringwatch.ingestion.repository.OutboxMessageRepository;
import com.ringwatch.ingestion.request.BatchIngestEventRequest;
import com.ringwatch.ingestion.response.BatchIngestResponse;
import com.ringwatch.ingestion.response.IngestionStatsResponse;
import com.ringwatch.ingestion.service.EventIngestionService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Service
public class EventIngestionServiceImpl implements EventIngestionService {

    private final AcceptedEventRepository eventRepository;
    private final OutboxMessageRepository outboxRepository;
    private final TransactionalEventWriter transactionalWriter;
    private final IdentifierHasher identifierHasher;
    private final Clock clock;
    private final Counter acceptedCounter;
    private final Counter duplicateCounter;

    public EventIngestionServiceImpl(
            AcceptedEventRepository eventRepository,
            OutboxMessageRepository outboxRepository,
            TransactionalEventWriter transactionalWriter,
            IdentifierHasher identifierHasher,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.eventRepository = eventRepository;
        this.outboxRepository = outboxRepository;
        this.transactionalWriter = transactionalWriter;
        this.identifierHasher = identifierHasher;
        this.clock = clock;
        this.acceptedCounter = Counter.builder("ringwatch.ingestion.events.accepted")
                .description("Distinct events durably persisted")
                .register(meterRegistry);
        this.duplicateCounter = Counter.builder("ringwatch.ingestion.events.duplicate")
                .description("Duplicate event_ids acknowledged idempotently")
                .register(meterRegistry);
    }

    @Override
    public IngestAck ingest(IngestEventRequest request, String idempotencyKeyHeader, String correlationId) {
        validateIdempotencyKey(request.eventId(), idempotencyKeyHeader);

        // Validate and hash identifiers up-front so malformed requests fail with 400 even on duplicates
        List<HashedIdentifier> hashedIdentifiers = hashIdentifiers(request.identifiers());

        Optional<AcceptedEventEntity> existing = eventRepository.findByEventId(request.eventId());
        if (existing.isPresent()) {
            duplicateCounter.increment();
            return new IngestAck(existing.get().getEventId(), existing.get().getReceivedAt(), true);
        }

        // Truncate to microsecond precision to match PostgreSQL TIMESTAMPTZ storage exactly
        Instant receivedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        EventAccepted acceptedPayload = new EventAccepted(
                EventAccepted.CURRENT_VERSION,
                request.eventId(),
                request.type(),
                request.occurredAt(),
                receivedAt,
                request.accountId(),
                hashedIdentifiers,
                request.amount(),
                request.currency(),
                request.relatedEventId(),
                correlationId
        );

        String serializedPayload = serializePayload(acceptedPayload);

        AcceptedEventEntity eventEntity = new AcceptedEventEntity(
                request.eventId(),
                request.type(),
                request.accountId(),
                serializedPayload,
                correlationId,
                request.occurredAt(),
                receivedAt
        );

        OutboxMessageEntity outboxEntity = new OutboxMessageEntity(
                request.eventId(),
                KafkaTopics.EVENTS_ACCEPTED,
                request.accountId(),
                serializedPayload,
                correlationId,
                receivedAt
        );

        try {
            AcceptedEventEntity saved = transactionalWriter.insertEventAndOutbox(eventEntity, outboxEntity);
            acceptedCounter.increment();
            return new IngestAck(saved.getEventId(), saved.getReceivedAt(), false);
        } catch (DataIntegrityViolationException raceOnUniqueEventId) {
            AcceptedEventEntity winner = eventRepository.findByEventId(request.eventId())
                    .orElseThrow(() -> raceOnUniqueEventId);
            duplicateCounter.increment();
            return new IngestAck(winner.getEventId(), winner.getReceivedAt(), true);
        }
    }

    @Override
    public BatchIngestResponse ingestBatch(BatchIngestEventRequest request, String correlationId) {
        List<IngestAck> acks = new ArrayList<>(request.events().size());
        int accepted = 0;
        int duplicates = 0;

        for (IngestEventRequest item : request.events()) {
            IngestAck ack = ingest(item, null, correlationId);
            acks.add(ack);
            if (ack.duplicate()) {
                duplicates++;
            } else {
                accepted++;
            }
        }
        return new BatchIngestResponse(accepted, duplicates, acks);
    }

    @Override
    public IngestionStatsResponse getStats() {
        return new IngestionStatsResponse(
                eventRepository.count(),
                outboxRepository.countByStatus(OutboxStatus.PENDING),
                outboxRepository.countByStatus(OutboxStatus.PUBLISHED),
                outboxRepository.countByStatus(OutboxStatus.FAILED),
                clock.instant()
        );
    }

    private void validateIdempotencyKey(String bodyEventId, String headerKey) {
        if (headerKey != null && !headerKey.isBlank() && !headerKey.trim().equals(bodyEventId)) {
            throw new IdempotencyMismatchException(
                    "Idempotency-Key header '" + headerKey.trim()
                            + "' does not match body event_id '" + bodyEventId + "'");
        }
    }

    private List<HashedIdentifier> hashIdentifiers(Map<String, String> rawIdentifiers) {
        if (rawIdentifiers == null || rawIdentifiers.isEmpty()) {
            return List.of();
        }
        Map<String, String> sorted = new TreeMap<>(rawIdentifiers);
        List<HashedIdentifier> hashed = new ArrayList<>(sorted.size());
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            EntityType type = EntityType.fromRequestKey(entry.getKey())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Unsupported identifier key: '" + entry.getKey() + "'"));
            hashed.add(new HashedIdentifier(type, identifierHasher.hash(type, entry.getValue())));
        }
        return hashed;
    }

    private static String serializePayload(EventAccepted payload) {
        try {
            return ContractsJson.mapper().writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize EventAccepted payload", e);
        }
    }
}


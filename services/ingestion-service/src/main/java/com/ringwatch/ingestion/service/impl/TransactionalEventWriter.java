package com.ringwatch.ingestion.service.impl;

import com.ringwatch.ingestion.model.AcceptedEventEntity;
import com.ringwatch.ingestion.model.OutboxMessageEntity;
import com.ringwatch.ingestion.repository.AcceptedEventRepository;
import com.ringwatch.ingestion.repository.OutboxMessageRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists the accepted event and its transactional outbox row in a dedicated transaction
 * ({@code REQUIRES_NEW}) so unique-constraint races on duplicate {@code event_id}s roll back
 * cleanly without poisoning the caller's Hibernate session (spec §6.1).
 */
@Component
public class TransactionalEventWriter {

    private final AcceptedEventRepository eventRepository;
    private final OutboxMessageRepository outboxRepository;

    public TransactionalEventWriter(
            AcceptedEventRepository eventRepository,
            OutboxMessageRepository outboxRepository
    ) {
        this.eventRepository = eventRepository;
        this.outboxRepository = outboxRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AcceptedEventEntity insertEventAndOutbox(
            AcceptedEventEntity eventEntity,
            OutboxMessageEntity outboxEntity
    ) {
        AcceptedEventEntity saved = eventRepository.save(eventEntity);
        outboxRepository.save(outboxEntity);
        eventRepository.flush();
        outboxRepository.flush();
        return saved;
    }
}


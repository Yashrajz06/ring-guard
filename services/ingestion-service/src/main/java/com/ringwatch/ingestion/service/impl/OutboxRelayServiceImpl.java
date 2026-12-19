package com.ringwatch.ingestion.service.impl;

import com.ringwatch.ingestion.config.IngestionProperties;
import com.ringwatch.ingestion.domain.OutboxStatus;
import com.ringwatch.ingestion.model.OutboxMessageEntity;
import com.ringwatch.ingestion.repository.OutboxMessageRepository;
import com.ringwatch.ingestion.service.EventArchiveService;
import com.ringwatch.ingestion.service.OutboxRelayService;
import com.ringwatch.ingestion.utils.CorrelationIdUtils;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Polls {@code outbox} rows in insertion order ({@code id ASC}), publishes them synchronously
 * to Kafka ({@code acks=all}), and marks them {@code PUBLISHED} (spec §6.1, §7).
 * <p>
 * If a crash occurs between Kafka acknowledgment and the DB update, the row is re-published on
 * restart; downstream consumers deduplicate on {@code event_id}.
 */
@Service
public class OutboxRelayServiceImpl implements OutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayServiceImpl.class);

    private final OutboxMessageRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final EventArchiveService archiveService;
    private final IngestionProperties properties;
    private final TransactionTemplate txTemplate;
    private final Clock clock;
    private final Counter publishedCounter;
    private final Counter failureCounter;

    public OutboxRelayServiceImpl(
            OutboxMessageRepository outboxRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            EventArchiveService archiveService,
            IngestionProperties properties,
            TransactionTemplate txTemplate,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.archiveService = archiveService;
        this.properties = properties;
        this.txTemplate = txTemplate;
        this.clock = clock;
        this.publishedCounter = Counter.builder("ringwatch.ingestion.outbox.published")
                .description("Outbox events relayed to Kafka")
                .register(meterRegistry);
        this.failureCounter = Counter.builder("ringwatch.ingestion.outbox.failures")
                .description("Outbox Kafka relay failures")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${ringwatch.ingestion.outbox.poll-delay-ms:200}")
    public void scheduledRelay() {
        relayNextBatch();
    }

    @Override
    public synchronized int relayNextBatch() {
        int batchSize = properties.outbox().batchSize();
        List<OutboxMessageEntity> pending = outboxRepository.findByStatusOrderByIdAsc(
                OutboxStatus.PENDING, PageRequest.of(0, batchSize));

        if (pending.isEmpty()) {
            return 0;
        }

        List<OutboxMessageEntity> succeeded = new ArrayList<>(pending.size());
        long timeoutMs = properties.outbox().sendTimeoutMs();
        int maxAttempts = properties.outbox().maxAttempts();

        for (OutboxMessageEntity msg : pending) {
            try {
                ProducerRecord<String, String> record = new ProducerRecord<>(
                        msg.getTopic(), msg.getPartitionKey(), msg.getPayloadJson());
                record.headers().add(
                        CorrelationIdUtils.HEADER_NAME,
                        msg.getCorrelationId().getBytes(StandardCharsets.UTF_8));
                record.headers().add(
                        "event_id",
                        msg.getEventId().getBytes(StandardCharsets.UTF_8));

                kafkaTemplate.send(record).get(timeoutMs, TimeUnit.MILLISECONDS);
                msg.markPublished(clock.instant());
                succeeded.add(msg);
                publishedCounter.increment();
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                failureCounter.increment();
                recordFailure(msg.getId(), ex.getMessage(), maxAttempts);
                // Preserve strict ingestion order on rw.events.accepted: stop batch on transient broker failure
                break;
            }
        }

        if (!succeeded.isEmpty()) {
            txTemplate.executeWithoutResult(status -> outboxRepository.saveAll(succeeded));
            archiveService.archiveBatch(succeeded);
        }

        return succeeded.size();
    }

    private void recordFailure(Long outboxId, String rawError, int maxAttempts) {
        txTemplate.executeWithoutResult(status -> outboxRepository.findById(outboxId).ifPresent(entity -> {
            entity.incrementAttempts();
            String safeMsg = rawError == null
                    ? "Kafka send failed"
                    : (rawError.length() > 1000 ? rawError.substring(0, 1000) : rawError);
            entity.setLastError(safeMsg);
            if (entity.getAttempts() >= maxAttempts) {
                entity.setStatus(OutboxStatus.FAILED);
                log.error("Outbox message id={} eventId={} exceeded maxAttempts={} and marked FAILED: {}",
                        entity.getId(), entity.getEventId(), maxAttempts, safeMsg);
            } else {
                log.warn("Transient outbox relay failure for eventId={} (attempt {}/{}): {}",
                        entity.getEventId(), entity.getAttempts(), maxAttempts, safeMsg);
            }
            outboxRepository.save(entity);
        }));
    }
}


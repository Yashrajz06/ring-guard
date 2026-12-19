package com.ringwatch.cases.service.impl;

import com.ringwatch.cases.config.CaseServiceProperties;
import com.ringwatch.cases.model.DecisionOutboxEntity;
import com.ringwatch.cases.repository.DecisionOutboxRepository;
import com.ringwatch.cases.service.DecisionOutboxRelayService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class DecisionOutboxRelayServiceImpl implements DecisionOutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(DecisionOutboxRelayServiceImpl.class);

    private final DecisionOutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final CaseServiceProperties properties;
    private final Clock clock;
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public DecisionOutboxRelayServiceImpl(
            DecisionOutboxRepository outboxRepository,
            KafkaTemplate<String, String> casesKafkaTemplate,
            CaseServiceProperties properties,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = casesKafkaTemplate;
        this.properties = properties;
        this.clock = clock;
        this.publishedCounter = Counter.builder("ringwatch.cases.outbox.published").register(meterRegistry);
        this.failedCounter = Counter.builder("ringwatch.cases.outbox.failed").register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${ringwatch.cases.outbox-poll-interval-ms:200}")
    public void scheduledRelay() {
        if (Boolean.TRUE.equals(properties.outboxRelayEnabled())) {
            relayPendingDecisions();
        }
    }

    @Override
    public synchronized int relayPendingDecisions() {
        List<DecisionOutboxEntity> batch = outboxRepository.findByPublishedAtIsNullOrderByIdAsc(
                PageRequest.of(0, properties.outboxBatchSize())
        );
        if (batch.isEmpty()) {
            return 0;
        }

        int published = 0;
        for (DecisionOutboxEntity row : batch) {
            try {
                kafkaTemplate.send(row.getTopic(), row.getCaseId(), row.getPayloadJson())
                        .get(5, TimeUnit.SECONDS);
                row.setPublishedAt(clock.instant());
                outboxRepository.save(row);
                published++;
                publishedCounter.increment();
            } catch (Exception ex) {
                failedCounter.increment();
                log.warn(
                        "Transient failure publishing CaseDecisionMade eventId={} caseId={} to {}; will retry in order",
                        row.getEventId(),
                        row.getCaseId(),
                        row.getTopic(),
                        ex
                );
                break;
            }
        }
        return published;
    }

    @Override
    public long countPending() {
        return outboxRepository.countByPublishedAtIsNull();
    }

    @Override
    public long countPublished() {
        return outboxRepository.countByPublishedAtIsNotNull();
    }
}


package com.ringwatch.scoring.service.impl;

import com.ringwatch.scoring.config.RiskScoringProperties;
import com.ringwatch.scoring.model.AlertOutboxEntity;
import com.ringwatch.scoring.repository.AlertOutboxRepository;
import com.ringwatch.scoring.service.AlertOutboxRelayService;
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
public class AlertOutboxRelayServiceImpl implements AlertOutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(AlertOutboxRelayServiceImpl.class);

    private final AlertOutboxRepository alertOutboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final RiskScoringProperties properties;
    private final Clock clock;
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public AlertOutboxRelayServiceImpl(
            AlertOutboxRepository alertOutboxRepository,
            KafkaTemplate<String, String> scoringKafkaTemplate,
            RiskScoringProperties properties,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.alertOutboxRepository = alertOutboxRepository;
        this.kafkaTemplate = scoringKafkaTemplate;
        this.properties = properties;
        this.clock = clock;
        this.publishedCounter = Counter.builder("ringwatch.scoring.outbox.published").register(meterRegistry);
        this.failedCounter = Counter.builder("ringwatch.scoring.outbox.failed").register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${ringwatch.scoring.outbox-poll-interval-ms:200}")
    public void scheduledRelay() {
        if (Boolean.TRUE.equals(properties.outboxRelayEnabled())) {
            relayPendingAlerts();
        }
    }

    @Override
    public synchronized int relayPendingAlerts() {
        List<AlertOutboxEntity> batch = alertOutboxRepository.findByPublishedAtIsNullOrderByIdAsc(
                PageRequest.of(0, properties.outboxBatchSize())
        );
        if (batch.isEmpty()) {
            return 0;
        }

        int published = 0;
        for (AlertOutboxEntity row : batch) {
            try {
                kafkaTemplate.send(row.getTopic(), row.getClusterId(), row.getPayloadJson())
                        .get(5, TimeUnit.SECONDS);
                row.setPublishedAt(clock.instant());
                alertOutboxRepository.save(row);
                published++;
                publishedCounter.increment();
            } catch (Exception ex) {
                failedCounter.increment();
                log.warn(
                        "Transient failure publishing AlertRaised eventId={} clusterId={} to {}; will retry in order",
                        row.getEventId(),
                        row.getClusterId(),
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
        return alertOutboxRepository.countByPublishedAtIsNull();
    }

    @Override
    public long countPublished() {
        return alertOutboxRepository.countByPublishedAtIsNotNull();
    }
}


package com.ringwatch.graphbuilder.service.impl;

import com.ringwatch.graphbuilder.config.GraphBuilderProperties;
import com.ringwatch.graphbuilder.model.ClusterOutboxEntity;
import com.ringwatch.graphbuilder.repository.ClusterOutboxRepository;
import com.ringwatch.graphbuilder.service.ClusterOutboxRelayService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class ClusterOutboxRelayServiceImpl implements ClusterOutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(ClusterOutboxRelayServiceImpl.class);

    private final ClusterOutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final GraphBuilderProperties properties;
    private final Clock clock;
    private final Counter publishedCounter;
    private final Counter failedCounter;

    public ClusterOutboxRelayServiceImpl(
            ClusterOutboxRepository outboxRepository,
            KafkaTemplate<String, String> graphKafkaTemplate,
            GraphBuilderProperties properties,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = graphKafkaTemplate;
        this.properties = properties;
        this.clock = clock;
        this.publishedCounter = Counter.builder("ringwatch.graph.outbox.published").register(meterRegistry);
        this.failedCounter = Counter.builder("ringwatch.graph.outbox.failed").register(meterRegistry);
    }

    @Override
    public synchronized int relayPendingChanges() {
        List<ClusterOutboxEntity> batch = outboxRepository.findByPublishedAtIsNullOrderByIdAsc(
                PageRequest.of(0, properties.outboxBatchSize())
        );
        if (batch.isEmpty()) {
            return 0;
        }

        int published = 0;
        for (ClusterOutboxEntity row : batch) {
            try {
                kafkaTemplate.send(row.getTopic(), row.getClusterId(), row.getPayloadJson())
                        .get(5, TimeUnit.SECONDS);
                row.setPublishedAt(clock.instant());
                outboxRepository.save(row);
                published++;
                publishedCounter.increment();
            } catch (Exception ex) {
                failedCounter.increment();
                log.warn(
                        "Transient failure publishing ClusterChanged eventId={} clusterId={} to {}; will retry in order",
                        row.getEventId(),
                        row.getClusterId(),
                        row.getTopic(),
                        ex
                );
                // Preserve strict ordering on rw.clusters.changed by stopping at first failure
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


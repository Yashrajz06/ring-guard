package com.ringwatch.graphbuilder.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.utils.ContractsJson;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

/**
 * Single-partition Kafka consumer for {@code rw.events.accepted} (spec §6.2, §7).
 */
@Service
public class GraphEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(GraphEventConsumer.class);

    private final GraphCoordinatorService coordinatorService;

    public GraphEventConsumer(GraphCoordinatorService coordinatorService) {
        this.coordinatorService = coordinatorService;
    }

    @KafkaListener(
            topics = KafkaTopics.EVENTS_ACCEPTED,
            containerFactory = "graphKafkaListenerContainerFactory"
    )
    public void onAcceptedEvent(ConsumerRecord<String, String> record) {
        EventAccepted event = parsePayload(record.value(), record.offset());
        coordinatorService.processAcceptedEvent(event, record.offset());
    }

    public EventAccepted parsePayload(String payload, long offset) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("Blank EventAccepted payload at offset=" + offset);
        }
        try {
            return ContractsJson.mapper().readValue(payload, EventAccepted.class);
        } catch (JsonProcessingException ex) {
            log.warn("Malformed EventAccepted JSON at offset={}: {}", offset, ex.getMessage());
            throw new IllegalArgumentException("Invalid EventAccepted payload at offset=" + offset, ex);
        }
    }
}

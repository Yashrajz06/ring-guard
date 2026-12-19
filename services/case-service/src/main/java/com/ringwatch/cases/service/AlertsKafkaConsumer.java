package com.ringwatch.cases.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.event.AlertRaised;
import com.ringwatch.contracts.utils.ContractsJson;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

/**
 * Kafka consumer for {@code rw.alerts.raised} (spec §6.4, §7).
 */
@Service
public class AlertsKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(AlertsKafkaConsumer.class);

    private final CaseWorkflowService workflowService;

    public AlertsKafkaConsumer(CaseWorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @KafkaListener(
            topics = KafkaTopics.ALERTS_RAISED,
            containerFactory = "casesKafkaListenerContainerFactory"
    )
    public void onAlertRaised(ConsumerRecord<String, String> record) {
        if (record.value() == null || record.value().isBlank()) {
            throw new IllegalArgumentException("Blank AlertRaised payload at offset=" + record.offset());
        }
        try {
            AlertRaised event = ContractsJson.mapper().readValue(record.value(), AlertRaised.class);
            workflowService.ingestAlertRaised(event);
        } catch (JsonProcessingException ex) {
            log.warn("Malformed AlertRaised JSON at offset={}: {}", record.offset(), ex.getMessage());
            throw new IllegalArgumentException("Malformed AlertRaised payload at offset=" + record.offset(), ex);
        }
    }
}


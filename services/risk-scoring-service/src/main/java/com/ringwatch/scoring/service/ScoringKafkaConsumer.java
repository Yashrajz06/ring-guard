package com.ringwatch.scoring.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.event.CaseDecisionMade;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.utils.ContractsJson;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

/**
 * Kafka consumer for {@code rw.clusters.changed} and {@code rw.cases.decisions} (spec §6.3, §7).
 */
@Service
public class ScoringKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(ScoringKafkaConsumer.class);

    private final RiskScoringService scoringService;

    public ScoringKafkaConsumer(RiskScoringService scoringService) {
        this.scoringService = scoringService;
    }

    @KafkaListener(
            topics = KafkaTopics.CLUSTERS_CHANGED,
            containerFactory = "scoringKafkaListenerContainerFactory"
    )
    public void onClusterChanged(ConsumerRecord<String, String> record) {
        ClusterChanged event = parsePayload(record.value(), ClusterChanged.class, record.topic(), record.offset());
        scoringService.handleClusterChanged(event);
    }

    @KafkaListener(
            topics = KafkaTopics.CASES_DECISIONS,
            containerFactory = "scoringKafkaListenerContainerFactory"
    )
    public void onCaseDecision(ConsumerRecord<String, String> record) {
        CaseDecisionMade decision = parsePayload(record.value(), CaseDecisionMade.class, record.topic(), record.offset());
        scoringService.handleCaseDecision(decision);
    }

    private static <T> T parsePayload(String payload, Class<T> targetType, String topic, long offset) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("Blank payload on topic=" + topic + " offset=" + offset);
        }
        try {
            return ContractsJson.mapper().readValue(payload, targetType);
        } catch (JsonProcessingException ex) {
            log.warn("Malformed JSON on topic={} offset={}: {}", topic, offset, ex.getMessage());
            throw new IllegalArgumentException("Malformed payload on topic=" + topic + " offset=" + offset, ex);
        }
    }
}


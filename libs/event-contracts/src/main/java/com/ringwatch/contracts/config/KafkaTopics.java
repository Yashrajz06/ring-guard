package com.ringwatch.contracts.config;

/**
 * Kafka topic names (spec §7). Created by {@code infra/kafka/create-topics.sh}.
 */
public final class KafkaTopics {

    /** Ingestion -> Graph Builder. Single partition: the MVP's ordered single-writer stream. */
    public static final String EVENTS_ACCEPTED = "rw.events.accepted";

    /** Graph Builder -> Risk Scoring. Keyed by cluster ID. */
    public static final String CLUSTERS_CHANGED = "rw.clusters.changed";

    /** Risk Scoring -> Case Service. Keyed by cluster ID. */
    public static final String ALERTS_RAISED = "rw.alerts.raised";

    /** Case Service -> Risk Scoring. Feedback loop. */
    public static final String CASES_DECISIONS = "rw.cases.decisions";

    private static final String DLQ_PREFIX = "rw.dlq.";

    /** Dead-letter topic for a given source topic, e.g. {@code rw.events.accepted -> rw.dlq.events.accepted}. */
    public static String dlqFor(String sourceTopic) {
        if (!sourceTopic.startsWith("rw.")) {
            throw new IllegalArgumentException("Not a RingWatch topic: " + sourceTopic);
        }
        return DLQ_PREFIX + sourceTopic.substring("rw.".length());
    }

    private KafkaTopics() {
    }
}


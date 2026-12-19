package com.ringwatch.contracts;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.contracts.event.AlertRaised;
import com.ringwatch.contracts.event.ClusterChanged;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.model.HashedIdentifier;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContractsJsonTest {

    private final ObjectMapper mapper = ContractsJson.mapper();

    @Test
    void parsesSpecExampleRequest() throws Exception {
        // Verbatim from spec §10
        String json = """
                {
                  "event_id": "evt_10001",
                  "type": "payment.attempted",
                  "occurred_at": "2026-11-05T18:30:00Z",
                  "account_id": "acc_8841",
                  "identifiers": {
                    "device": "dev_a91f",
                    "card": "card_77c2",
                    "ip": "203.0.113.9",
                    "email": "user@example.com",
                    "phone": "+910000000000"
                  },
                  "amount": 2500,
                  "currency": "INR"
                }
                """;

        IngestEventRequest req = mapper.readValue(json, IngestEventRequest.class);

        assertThat(req.eventId()).isEqualTo("evt_10001");
        assertThat(req.type()).isEqualTo(EventType.PAYMENT_ATTEMPTED);
        assertThat(req.occurredAt()).isEqualTo(Instant.parse("2026-11-05T18:30:00Z"));
        assertThat(req.identifiers()).containsEntry("device", "dev_a91f").hasSize(5);
        assertThat(req.amount()).isEqualByComparingTo(new BigDecimal("2500"));
        assertThat(req.relatedEventId()).isNull();
    }

    @Test
    void eventAcceptedRoundTripsWithSnakeCase() throws Exception {
        var event = new EventAccepted(
                EventAccepted.CURRENT_VERSION, "evt_1", EventType.ACCOUNT_CREATED,
                Instant.parse("2026-11-05T18:30:00Z"), Instant.parse("2026-11-05T18:30:01Z"),
                "acc_1", List.of(new HashedIdentifier(EntityType.DEVICE, "ab12")),
                null, null, null, "corr-1");

        String json = mapper.writeValueAsString(event);
        JsonNode tree = mapper.readTree(json);

        assertThat(tree.has("schema_version")).isTrue();
        assertThat(tree.get("type").asText()).isEqualTo("account.created");
        assertThat(tree.get("occurred_at").asText()).isEqualTo("2026-11-05T18:30:00Z");
        assertThat(tree.get("identifiers").get(0).get("type").asText()).isEqualTo("DEVICE");
        assertThat(mapper.readValue(json, EventAccepted.class)).isEqualTo(event);
    }

    @Test
    void toleratesUnknownFieldsFromNewerProducers() throws Exception {
        String json = """
                {"schema_version":1,"event_id":"c1","cluster_id":"cl_1","change_type":"MERGED",
                 "size":10,"account_count":4,"related_cluster_ids":["cl_2"],"graph_version":7,
                 "some_future_field":"x"}
                """;
        ClusterChanged cc = mapper.readValue(json, ClusterChanged.class);
        assertThat(cc.changeType()).isEqualTo(ClusterChanged.ChangeType.MERGED);
        assertThat(cc.relatedClusterIds()).containsExactly("cl_2");
    }

    @Test
    void alertReasonsRoundTrip() throws Exception {
        var alert = new AlertRaised(1, "a1", "cl_1", 0.87, 0.7, 12,
                List.of(new AlertRaised.Reason("SHARED_DEVICES", "12 accounts share 2 devices", 0.31)),
                "evt_9", Instant.parse("2026-11-05T18:30:01Z"), Instant.parse("2026-11-05T18:30:03Z"));
        assertThat(mapper.readValue(mapper.writeValueAsString(alert), AlertRaised.class)).isEqualTo(alert);
    }

    @Test
    void rejectsUnknownEventType() {
        assertThatThrownBy(() -> EventType.fromCode("wire.transfer"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resolvesIdentifierKeys() {
        assertThat(EntityType.fromRequestKey("Device")).contains(EntityType.DEVICE);
        assertThat(EntityType.fromRequestKey("account")).isEmpty();
        assertThat(EntityType.fromRequestKey("unknown")).isEmpty();
    }

    @Test
    void dlqNaming() {
        assertThat(KafkaTopics.dlqFor(KafkaTopics.EVENTS_ACCEPTED)).isEqualTo("rw.dlq.events.accepted");
    }
}


package com.ringwatch.ingestion.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ringwatch.contracts.config.KafkaTopics;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.contracts.domain.EventType;
import com.ringwatch.contracts.event.EventAccepted;
import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.contracts.response.IngestAck;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.ingestion.domain.OutboxStatus;
import com.ringwatch.ingestion.model.AcceptedEventEntity;
import com.ringwatch.ingestion.model.OutboxMessageEntity;
import com.ringwatch.ingestion.repository.AcceptedEventRepository;
import com.ringwatch.ingestion.repository.OutboxMessageRepository;
import com.ringwatch.ingestion.service.EventIngestionService;
import com.ringwatch.ingestion.service.OutboxRelayService;
import com.ringwatch.ingestion.utils.CorrelationIdUtils;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EventIngestionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AcceptedEventRepository eventRepository;

    @Autowired
    private OutboxMessageRepository outboxRepository;

    @Autowired
    private EventIngestionService ingestionService;

    @Autowired
    private OutboxRelayService outboxRelayService;

    @MockitoBean
    private KafkaTemplate<String, String> kafkaTemplate;

    @BeforeEach
    void cleanDb() {
        outboxRepository.deleteAll();
        eventRepository.deleteAll();
        reset(kafkaTemplate);
    }

    @Test
    void persistsHashedEventAndOutboxAtomicallyReturnsIdempotentAckAndRelaysToKafka() throws Exception {
        String rawPayload = """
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

        MvcResult firstRes = mockMvc.perform(post("/v1/events")
                        .header("Idempotency-Key", "evt_10001")
                        .header(CorrelationIdUtils.HEADER_NAME, "corr-ingest-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rawPayload))
                .andExpect(status().isAccepted())
                .andExpect(header().string(CorrelationIdUtils.HEADER_NAME, "corr-ingest-1"))
                .andExpect(jsonPath("$.event_id").value("evt_10001"))
                .andExpect(jsonPath("$.duplicate").value(false))
                .andReturn();

        IngestAck firstAck = objectMapper.readValue(
                firstRes.getResponse().getContentAsString(), IngestAck.class);

        // Duplicate submission returns 202 with original received_at and duplicate=true
        MvcResult dupRes = mockMvc.perform(post("/v1/events")
                        .header("Idempotency-Key", "evt_10001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rawPayload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.event_id").value("evt_10001"))
                .andExpect(jsonPath("$.duplicate").value(true))
                .andReturn();

        IngestAck dupAck = objectMapper.readValue(
                dupRes.getResponse().getContentAsString(), IngestAck.class);
        assertThat(dupAck.receivedAt()).isEqualTo(firstAck.receivedAt());
        assertThat(eventRepository.count()).isEqualTo(1L);
        assertThat(outboxRepository.count()).isEqualTo(1L);

        // Verify raw PII never reached either DB table
        AcceptedEventEntity storedEvent = eventRepository.findByEventId("evt_10001").orElseThrow();
        OutboxMessageEntity outboxRow = outboxRepository.findByEventId("evt_10001").orElseThrow();
        for (String pii : List.of("dev_a91f", "card_77c2", "203.0.113.9", "user@example.com", "+910000000000")) {
            assertThat(storedEvent.getPayloadJson()).doesNotContain(pii);
            assertThat(outboxRow.getPayloadJson()).doesNotContain(pii);
        }
        assertThat(outboxRow.getStatus()).isEqualTo(OutboxStatus.PENDING);

        // Relay pending outbox row -> simulated transient broker failure first, then broker recovery
        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Broker temporarily unavailable"));
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(failedFuture);

        assertThat(outboxRelayService.relayNextBatch()).isZero();
        OutboxMessageEntity afterFailure = outboxRepository.findByEventId("evt_10001").orElseThrow();
        assertThat(afterFailure.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(afterFailure.getAttempts()).isEqualTo(1);
        assertThat(afterFailure.getLastError()).contains("Broker temporarily unavailable");

        // Broker recovers on next poll tick
        @SuppressWarnings("unchecked")
        SendResult<String, String> okResult = mock(SendResult.class);
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(okResult));

        assertThat(outboxRelayService.relayNextBatch()).isEqualTo(1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, String>> recordCaptor =
                ArgumentCaptor.forClass(ProducerRecord.class);
        // 1st call failed transiently + 2nd call succeeded on retry = 2 send invocations
        verify(kafkaTemplate, times(2)).send(recordCaptor.capture());

        ProducerRecord<String, String> sent = recordCaptor.getValue();
        assertThat(sent.topic()).isEqualTo(KafkaTopics.EVENTS_ACCEPTED);
        assertThat(sent.key()).isEqualTo("acc_8841");
        assertThat(new String(sent.headers().lastHeader(CorrelationIdUtils.HEADER_NAME).value(), StandardCharsets.UTF_8))
                .isEqualTo("corr-ingest-1");

        EventAccepted relayedEvent = ContractsJson.mapper().readValue(sent.value(), EventAccepted.class);
        assertThat(relayedEvent.eventId()).isEqualTo("evt_10001");
        assertThat(relayedEvent.identifiers()).hasSize(5);
        assertThat(relayedEvent.identifiers())
                .extracting(h -> h.type())
                .containsExactlyInAnyOrder(
                        EntityType.CARD, EntityType.DEVICE, EntityType.EMAIL, EntityType.IP, EntityType.PHONE);

        OutboxMessageEntity afterSuccess = outboxRepository.findByEventId("evt_10001").orElseThrow();
        assertThat(afterSuccess.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(afterSuccess.getPublishedAt()).isNotNull();

        mockMvc.perform(get("/v1/ingestion/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_persisted_events").value(1))
                .andExpect(jsonPath("$.pending_outbox_messages").value(0))
                .andExpect(jsonPath("$.published_outbox_messages").value(1));
    }

    @Test
    void handlesConcurrentDuplicateRaceWithout500Errors() throws Exception {
        IngestEventRequest raceEvent = new IngestEventRequest(
                "evt_race_001",
                EventType.LOGIN_SUCCEEDED,
                Instant.parse("2026-11-06T12:00:00Z"),
                "acc_race",
                Map.of("device", "dev_race_1"),
                BigDecimal.ZERO,
                null,
                null
        );

        int threads = 10;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<IngestAck>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> ingestionService.ingest(raceEvent, "evt_race_001", "corr-race")));
            }
            List<IngestAck> acks = new ArrayList<>(threads);
            for (Future<IngestAck> f : futures) {
                acks.add(f.get());
            }

            long nonDuplicates = acks.stream().filter(a -> !a.duplicate()).count();
            long duplicates = acks.stream().filter(IngestAck::duplicate).count();

            assertThat(nonDuplicates).isEqualTo(1L);
            assertThat(duplicates).isEqualTo(threads - 1L);
            assertThat(eventRepository.count()).isEqualTo(1L);
            assertThat(outboxRepository.count()).isEqualTo(1L);
        }
    }

    @Test
    void rejectsIdempotencyMismatchUnknownIdentifiersAndOversizedPayloads() throws Exception {
        String validBody = """
                {
                  "event_id": "evt_200",
                  "type": "login.succeeded",
                  "occurred_at": "2026-11-06T12:00:00Z",
                  "account_id": "acc_1",
                  "identifiers": {"device": "dev_1"}
                }
                """;

        // 1. Mismatched Idempotency-Key header vs body event_id -> 400
        mockMvc.perform(post("/v1/events")
                        .header("Idempotency-Key", "evt_different")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_MISMATCH"));

        // 2. Unsupported identifier key -> 400
        String unknownKeyBody = """
                {
                  "event_id": "evt_201",
                  "type": "login.succeeded",
                  "occurred_at": "2026-11-06T12:00:00Z",
                  "account_id": "acc_1",
                  "identifiers": {"ssn": "123-45-6789"}
                }
                """;
        mockMvc.perform(post("/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unknownKeyBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // 3. Oversized payload (> 2048 bytes configured in application-test.yml) -> 413
        String oversized = "{\"event_id\":\"evt_big\",\"padding\":\"" + "x".repeat(3000) + "\"}";
        mockMvc.perform(post("/v1/events")
                        .header(CorrelationIdUtils.HEADER_NAME, "corr-big")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oversized))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(header().string(CorrelationIdUtils.HEADER_NAME, "corr-big"))
                .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
    }
}


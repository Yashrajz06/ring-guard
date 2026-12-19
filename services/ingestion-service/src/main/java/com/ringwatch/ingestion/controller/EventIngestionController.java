package com.ringwatch.ingestion.controller;

import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.contracts.response.IngestAck;
import com.ringwatch.ingestion.request.BatchIngestEventRequest;
import com.ringwatch.ingestion.response.BatchIngestResponse;
import com.ringwatch.ingestion.response.IngestionStatsResponse;
import com.ringwatch.ingestion.service.EventIngestionService;
import com.ringwatch.ingestion.utils.CorrelationIdUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Event ingestion endpoints (spec §10: {@code POST /v1/events} returning {@code 202 Accepted}).
 */
@RestController
@RequestMapping("/v1")
public class EventIngestionController {

    private final EventIngestionService ingestionService;

    public EventIngestionController(EventIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/events")
    public ResponseEntity<IngestAck> ingestEvent(
            @Valid @RequestBody IngestEventRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest servletRequest
    ) {
        String corrId = CorrelationIdUtils.resolve(servletRequest);
        IngestAck ack = ingestionService.ingest(request, idempotencyKey, corrId);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .header(CorrelationIdUtils.HEADER_NAME, corrId)
                .body(ack);
    }

    @PostMapping("/events/batch")
    public ResponseEntity<BatchIngestResponse> ingestBatch(
            @Valid @RequestBody BatchIngestEventRequest request,
            HttpServletRequest servletRequest
    ) {
        String corrId = CorrelationIdUtils.resolve(servletRequest);
        BatchIngestResponse response = ingestionService.ingestBatch(request, corrId);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .header(CorrelationIdUtils.HEADER_NAME, corrId)
                .body(response);
    }

    @GetMapping("/ingestion/stats")
    public IngestionStatsResponse getStats() {
        return ingestionService.getStats();
    }
}


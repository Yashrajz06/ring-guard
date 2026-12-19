package com.ringwatch.ingestion.service;

import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.contracts.response.IngestAck;
import com.ringwatch.ingestion.request.BatchIngestEventRequest;
import com.ringwatch.ingestion.response.BatchIngestResponse;
import com.ringwatch.ingestion.response.IngestionStatsResponse;

public interface EventIngestionService {

    IngestAck ingest(IngestEventRequest request, String idempotencyKeyHeader, String correlationId);

    BatchIngestResponse ingestBatch(BatchIngestEventRequest request, String correlationId);

    IngestionStatsResponse getStats();
}


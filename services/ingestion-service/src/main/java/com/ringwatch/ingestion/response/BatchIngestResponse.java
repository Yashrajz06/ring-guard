package com.ringwatch.ingestion.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.response.IngestAck;

import java.util.List;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record BatchIngestResponse(
        int acceptedCount,
        int duplicateCount,
        List<IngestAck> acknowledgments
) {
}


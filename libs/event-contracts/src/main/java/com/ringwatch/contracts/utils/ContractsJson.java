package com.ringwatch.contracts.utils;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * A plain {@link ObjectMapper} configured for RingWatch contracts, for use outside Spring
 * (tests, simulator CLI). Spring services can use their auto-configured mapper: snake_case
 * naming is declared on each record via {@code @JsonNaming}, so no global config is needed.
 */
public final class ContractsJson {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            // Forward compatibility: tolerate fields added by newer producers.
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    private ContractsJson() {
    }
}


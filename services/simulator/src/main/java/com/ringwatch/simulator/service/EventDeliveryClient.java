package com.ringwatch.simulator.service;

import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.contracts.response.IngestAck;

/**
 * Delivers generated events to the Ingestion Service ({@code POST /v1/events}).
 */
public interface EventDeliveryClient {

    IngestAck deliver(IngestEventRequest event, String correlationId);
}


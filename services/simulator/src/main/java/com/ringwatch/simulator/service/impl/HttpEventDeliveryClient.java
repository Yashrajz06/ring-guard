package com.ringwatch.simulator.service.impl;

import com.ringwatch.contracts.request.IngestEventRequest;
import com.ringwatch.contracts.response.IngestAck;
import com.ringwatch.simulator.config.SimulatorProperties;
import com.ringwatch.simulator.service.EventDeliveryClient;
import com.ringwatch.simulator.utils.CorrelationIdUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class HttpEventDeliveryClient implements EventDeliveryClient {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final RestClient restClient;
    private final SimulatorProperties properties;

    public HttpEventDeliveryClient(RestClient ingestionRestClient, SimulatorProperties properties) {
        this.restClient = ingestionRestClient;
        this.properties = properties;
    }

    @Override
    public IngestAck deliver(IngestEventRequest event, String correlationId) {
        var spec = restClient.post()
                .uri("/v1/events")
                .contentType(MediaType.APPLICATION_JSON)
                .header(IDEMPOTENCY_HEADER, event.eventId())
                .header(CorrelationIdUtils.HEADER_NAME, correlationId);

        if (properties.authToken() != null && !properties.authToken().isBlank()) {
            spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.authToken().trim());
        }

        return spec.body(event)
                .retrieve()
                .body(IngestAck.class);
    }
}


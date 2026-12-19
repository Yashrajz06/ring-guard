package com.ringwatch.scoring.service.impl;

import com.ringwatch.scoring.response.GraphClusterDetailPayload;
import com.ringwatch.scoring.response.GraphSubgraphPayload;
import com.ringwatch.scoring.service.GraphBuilderClient;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Optional;

@Service
public class HttpGraphBuilderClient implements GraphBuilderClient {

    private final RestClient restClient;

    public HttpGraphBuilderClient(RestClient graphBuilderRestClient) {
        this.restClient = graphBuilderRestClient;
    }

    @Override
    public Optional<GraphClusterDetailPayload> fetchClusterDetail(String clusterId) {
        try {
            GraphClusterDetailPayload body = restClient.get()
                    .uri("/v1/clusters/{id}", clusterId)
                    .retrieve()
                    .body(GraphClusterDetailPayload.class);
            return Optional.ofNullable(body);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(404))) {
                return Optional.empty();
            }
            throw ex;
        }
    }

    @Override
    public Optional<GraphSubgraphPayload> fetchClusterSubgraph(String clusterId, int maxNodes) {
        try {
            GraphSubgraphPayload body = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1/clusters/{id}/graph")
                            .queryParam("maxNodes", maxNodes)
                            .build(clusterId))
                    .retrieve()
                    .body(GraphSubgraphPayload.class);
            return Optional.ofNullable(body);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(404))) {
                return Optional.empty();
            }
            throw ex;
        }
    }
}


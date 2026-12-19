package com.ringwatch.gateway.service;

import com.ringwatch.gateway.request.ProxyForwardRequest;
import com.ringwatch.gateway.response.GatewayStatsResponse;
import org.springframework.http.ResponseEntity;

public interface GatewayProxyService {

    ResponseEntity<byte[]> forward(ProxyForwardRequest request);

    GatewayStatsResponse getStats();

    void recordRateLimited();

    void recordUnauthorized();
}


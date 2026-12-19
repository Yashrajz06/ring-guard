package com.ringwatch.gateway.request;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

public record ProxyForwardRequest(
        HttpMethod method,
        String rawPath,
        String rawQuery,
        HttpHeaders headers,
        byte[] body,
        String correlationId
) {
}


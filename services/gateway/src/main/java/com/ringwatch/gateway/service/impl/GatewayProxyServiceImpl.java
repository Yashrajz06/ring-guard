package com.ringwatch.gateway.service.impl;

import com.ringwatch.gateway.config.GatewayProperties;
import com.ringwatch.gateway.domain.DownstreamService;
import com.ringwatch.gateway.exception.GatewayUpstreamException;
import com.ringwatch.gateway.model.RouteAuditRecord;
import com.ringwatch.gateway.repository.RouteAuditRepository;
import com.ringwatch.gateway.request.ProxyForwardRequest;
import com.ringwatch.gateway.response.GatewayStatsResponse;
import com.ringwatch.gateway.service.GatewayProxyService;
import com.ringwatch.gateway.utils.CorrelationIdUtils;
import com.ringwatch.gateway.utils.RouteMatcherUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class GatewayProxyServiceImpl implements GatewayProxyService {

    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "host", "connection", "keep-alive", "proxy-authenticate",
            "proxy-authorization", "te", "trailer", "transfer-encoding", "upgrade", "content-length"
    );

    private final RestClient restClient;
    private final GatewayProperties properties;
    private final RouteAuditRepository auditRepository;
    private final Clock clock;

    private final AtomicLong totalForwarded = new AtomicLong();
    private final AtomicLong rateLimited = new AtomicLong();
    private final AtomicLong unauthorized = new AtomicLong();

    public GatewayProxyServiceImpl(
            RestClient gatewayRestClient,
            GatewayProperties properties,
            RouteAuditRepository auditRepository,
            Clock clock
    ) {
        this.restClient = gatewayRestClient;
        this.properties = properties;
        this.auditRepository = auditRepository;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<byte[]> forward(ProxyForwardRequest request) {
        DownstreamService targetService = RouteMatcherUtils.resolveTargetService(request.rawPath())
                .orElseThrow(() -> new IllegalArgumentException("No gateway route matches path: " + request.rawPath()));

        String baseUrl = properties.baseUrlFor(targetService);
        String fullUri = baseUrl + request.rawPath()
                + (request.rawQuery() != null && !request.rawQuery().isBlank() ? "?" + request.rawQuery() : "");

        Instant start = clock.instant();
        long startNanos = System.nanoTime();
        try {
            RestClient.RequestBodySpec spec = restClient
                    .method(request.method())
                    .uri(URI.create(fullUri))
                    .headers(outHeaders -> {
                        request.headers().forEach((name, values) -> {
                            if (!HOP_BY_HOP_HEADERS.contains(name.toLowerCase())) {
                                outHeaders.put(name, values);
                            }
                        });
                        outHeaders.set(CorrelationIdUtils.HEADER_NAME, request.correlationId());
                    });

            if (request.body() != null && request.body().length > 0) {
                spec = spec.body(request.body());
            }

            ResponseEntity<byte[]> upstreamResponse = spec.retrieve().toEntity(byte[].class);
            int statusCode = upstreamResponse.getStatusCode().value();
            recordSuccess(request, targetService, statusCode, startNanos, start);
            return sanitizeResponse(upstreamResponse, request.correlationId());
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            recordSuccess(request, targetService, statusCode, startNanos, start);
            HttpHeaders headers = new HttpHeaders();
            if (ex.getResponseHeaders() != null) {
                ex.getResponseHeaders().forEach((name, values) -> {
                    if (!HOP_BY_HOP_HEADERS.contains(name.toLowerCase())) {
                        headers.put(name, values);
                    }
                });
            }
            headers.set(CorrelationIdUtils.HEADER_NAME, request.correlationId());
            return ResponseEntity.status(ex.getStatusCode())
                    .headers(headers)
                    .body(ex.getResponseBodyAsByteArray());
        } catch (Exception ex) {
            throw new GatewayUpstreamException(
                    "Downstream service " + targetService + " unavailable at " + baseUrl,
                    ex
            );
        }
    }

    @Override
    public GatewayStatsResponse getStats() {
        Map<String, String> routes = new LinkedHashMap<>();
        for (DownstreamService s : DownstreamService.values()) {
            routes.put(s.name(), properties.baseUrlFor(s));
        }
        return new GatewayStatsResponse(
                totalForwarded.get(),
                rateLimited.get(),
                unauthorized.get(),
                routes,
                auditRepository.recent(25),
                clock.instant()
        );
    }

    @Override
    public void recordRateLimited() {
        rateLimited.incrementAndGet();
    }

    @Override
    public void recordUnauthorized() {
        unauthorized.incrementAndGet();
    }

    private void recordSuccess(
            ProxyForwardRequest request,
            DownstreamService targetService,
            int statusCode,
            long startNanos,
            Instant start
    ) {
        totalForwarded.incrementAndGet();
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        auditRepository.record(new RouteAuditRecord(
                request.correlationId(),
                request.method().name(),
                request.rawPath(),
                targetService,
                statusCode,
                durationMs,
                start
        ));
    }

    private static ResponseEntity<byte[]> sanitizeResponse(ResponseEntity<byte[]> upstream, String cid) {
        HttpHeaders headers = new HttpHeaders();
        upstream.getHeaders().forEach((name, values) -> {
            if (!HOP_BY_HOP_HEADERS.contains(name.toLowerCase())) {
                headers.put(name, values);
            }
        });
        headers.set(CorrelationIdUtils.HEADER_NAME, cid);
        return ResponseEntity.status(upstream.getStatusCode())
                .headers(headers)
                .body(upstream.getBody());
    }
}


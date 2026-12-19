package com.ringwatch.gateway.controller;

import com.ringwatch.gateway.request.ProxyForwardRequest;
import com.ringwatch.gateway.response.GatewayStatsResponse;
import com.ringwatch.gateway.service.GatewayProxyService;
import com.ringwatch.gateway.utils.CorrelationIdUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
public class GatewayController {

    private final GatewayProxyService proxyService;

    public GatewayController(GatewayProxyService proxyService) {
        this.proxyService = proxyService;
    }

    @GetMapping("/v1/gateway/stats")
    public ResponseEntity<GatewayStatsResponse> getGatewayStats(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(proxyService.getStats());
    }

    @RequestMapping("/v1/**")
    public ResponseEntity<byte[]> proxyV1Routes(
            HttpServletRequest request,
            @RequestHeader HttpHeaders headers
    ) throws IOException {
        String cid = CorrelationIdUtils.resolve(request);
        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        byte[] body = StreamUtils.copyToByteArray(request.getInputStream());
        ProxyForwardRequest forwardRequest = new ProxyForwardRequest(
                method,
                request.getRequestURI(),
                request.getQueryString(),
                headers,
                body,
                cid
        );
        return proxyService.forward(forwardRequest);
    }
}


package com.ringwatch.gateway.exception;

import com.ringwatch.gateway.response.ApiErrorResponse;
import com.ringwatch.gateway.utils.CorrelationIdUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleBadRequest(
            IllegalArgumentException ex,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(new ApiErrorResponse("BAD_REQUEST", ex.getMessage(), List.of(), cid, Instant.now()));
    }

    @ExceptionHandler(GatewayUpstreamException.class)
    public ResponseEntity<ApiErrorResponse> handleUpstream(
            GatewayUpstreamException ex,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        log.warn("Upstream service unreachable [correlationId={}]: {}", cid, ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(new ApiErrorResponse("BAD_GATEWAY", ex.getMessage(), List.of(), cid, Instant.now()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(
            Exception ex,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        log.error("Unhandled gateway error [correlationId={}]", cid, ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(new ApiErrorResponse("INTERNAL_ERROR", "Unexpected gateway error", List.of(), cid, Instant.now()));
    }
}


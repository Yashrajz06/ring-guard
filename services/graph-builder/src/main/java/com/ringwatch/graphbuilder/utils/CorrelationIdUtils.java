package com.ringwatch.graphbuilder.utils;

import jakarta.servlet.http.HttpServletRequest;

import java.util.UUID;

public final class CorrelationIdUtils {

    public static final String HEADER_NAME = "X-Correlation-Id";

    public static String resolve(HttpServletRequest request) {
        if (request != null) {
            String header = request.getHeader(HEADER_NAME);
            if (header != null && !header.isBlank()) {
                return header.trim();
            }
        }
        return UUID.randomUUID().toString();
    }

    private CorrelationIdUtils() {
    }
}


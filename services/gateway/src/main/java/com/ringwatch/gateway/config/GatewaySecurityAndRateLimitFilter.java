package com.ringwatch.gateway.config;

import com.ringwatch.contracts.domain.AnalystRole;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.JwtTokenUtils;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;
import com.ringwatch.gateway.response.ApiErrorResponse;
import com.ringwatch.gateway.service.GatewayProxyService;
import com.ringwatch.gateway.service.GatewayRateLimiterService;
import com.ringwatch.gateway.utils.CorrelationIdUtils;
import com.ringwatch.gateway.utils.RouteMatcherUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Edge filter handling CORS headers, per-caller rate limiting, and JWT RBAC verification (spec §6, §10, §12).
 */
@Component
public class GatewaySecurityAndRateLimitFilter extends OncePerRequestFilter {

    private final GatewayProperties properties;
    private final JwtTokenUtils jwtTokenUtils;
    private final GatewayRateLimiterService rateLimiterService;
    private final GatewayProxyService proxyService;
    private final Clock clock;

    public GatewaySecurityAndRateLimitFilter(
            GatewayProperties properties,
            JwtTokenUtils jwtTokenUtils,
            GatewayRateLimiterService rateLimiterService,
            GatewayProxyService proxyService,
            Clock clock
    ) {
        this.properties = properties;
        this.jwtTokenUtils = jwtTokenUtils;
        this.rateLimiterService = rateLimiterService;
        this.proxyService = proxyService;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        applyCorsHeaders(request, response);

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            response.setStatus(HttpStatus.NO_CONTENT.value());
            return;
        }

        String path = request.getRequestURI();
        if (path.startsWith("/actuator")) {
            filterChain.doFilter(request, response);
            return;
        }

        String callerKey = request.getRemoteAddr() != null ? request.getRemoteAddr() : "local";
        if (!rateLimiterService.tryAcquire(callerKey)) {
            proxyService.recordRateLimited();
            writeError(request, response, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Gateway rate limit exceeded");
            return;
        }

        if (RouteMatcherUtils.isPublicRoute(request.getMethod(), path)) {
            filterChain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            proxyService.recordUnauthorized();
            writeError(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing Bearer token");
            return;
        }

        String rawToken = authHeader.substring("Bearer ".length()).trim();
        TokenClaims claims;
        try {
            claims = jwtTokenUtils.verify(rawToken, clock.instant());
        } catch (IllegalArgumentException ex) {
            proxyService.recordUnauthorized();
            writeError(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", ex.getMessage());
            return;
        }

        if (!claims.isAccessToken()) {
            proxyService.recordUnauthorized();
            writeError(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Access token required");
            return;
        }

        AnalystRole requiredRole = RouteMatcherUtils.requiredRoleFor(request.getMethod(), path);
        if (!claims.role().hasPrivilegeOf(requiredRole)) {
            writeError(
                    request,
                    response,
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Role " + claims.role() + " lacks required privilege " + requiredRole
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void applyCorsHeaders(HttpServletRequest request, HttpServletResponse response) {
        String origin = request.getHeader("Origin");
        if (origin != null && !origin.isBlank()) {
            response.setHeader("Access-Control-Allow-Origin", origin);
        } else {
            String firstOrigin = properties.allowedOrigins().split(",")[0].trim();
            response.setHeader("Access-Control-Allow-Origin", firstOrigin);
        }
        response.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        response.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Idempotency-Key, X-Correlation-Id");
        response.setHeader("Access-Control-Expose-Headers", "X-Correlation-Id");
        response.setHeader("Access-Control-Allow-Credentials", "true");
    }

    private void writeError(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            String code,
            String message
    ) throws IOException {
        String cid = CorrelationIdUtils.resolve(request);
        ApiErrorResponse payload = new ApiErrorResponse(code, message, List.of(), cid, Instant.now(clock));
        response.setStatus(status.value());
        response.setHeader(CorrelationIdUtils.HEADER_NAME, cid);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ContractsJson.mapper().writeValue(response.getOutputStream(), payload);
    }
}


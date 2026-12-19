package com.ringwatch.cases.config;

import com.ringwatch.cases.response.ApiErrorResponse;
import com.ringwatch.cases.utils.AuthenticatedAnalystContext;
import com.ringwatch.cases.utils.CorrelationIdUtils;
import com.ringwatch.contracts.domain.AnalystRole;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.JwtTokenUtils;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;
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
 * Enforces JWT authentication and role-based access control on {@code /v1/**} routes (spec §10, §12).
 */
@Component
public class RbacAuthFilter extends OncePerRequestFilter {

    private final JwtTokenUtils jwtTokenUtils;
    private final Clock clock;

    public RbacAuthFilter(JwtTokenUtils jwtTokenUtils, Clock clock) {
        this.jwtTokenUtils = jwtTokenUtils;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        return path.startsWith("/actuator")
                || "/v1/auth/login".equals(path)
                || "/v1/auth/refresh".equals(path);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            writeError(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing Bearer token");
            return;
        }

        String rawToken = authHeader.substring("Bearer ".length()).trim();
        TokenClaims claims;
        try {
            claims = jwtTokenUtils.verify(rawToken, clock.instant());
        } catch (IllegalArgumentException ex) {
            writeError(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", ex.getMessage());
            return;
        }

        if (!claims.isAccessToken()) {
            writeError(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Access token required");
            return;
        }

        AnalystRole requiredRole = requiredRoleFor(request.getRequestURI());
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

        request.setAttribute(AuthenticatedAnalystContext.ATTR_NAME, claims);
        filterChain.doFilter(request, response);
    }

    private static AnalystRole requiredRoleFor(String path) {
        if (path.startsWith("/v1/ops/") || path.startsWith("/v1/audit")) {
            return AnalystRole.LEAD;
        }
        return AnalystRole.ANALYST;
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


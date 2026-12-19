package com.ringwatch.cases.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.ringwatch.cases.config.CaseServiceProperties;
import com.ringwatch.cases.exception.UnauthorizedException;
import com.ringwatch.cases.model.AnalystEntity;
import com.ringwatch.cases.model.AuditLogEntity;
import com.ringwatch.cases.model.RefreshTokenEntity;
import com.ringwatch.cases.repository.AnalystRepository;
import com.ringwatch.cases.repository.AuditLogRepository;
import com.ringwatch.cases.repository.RefreshTokenRepository;
import com.ringwatch.cases.request.LoginRequest;
import com.ringwatch.cases.request.RefreshTokenRequest;
import com.ringwatch.cases.response.AnalystProfileResponse;
import com.ringwatch.cases.response.AuthTokenResponse;
import com.ringwatch.cases.service.AuthService;
import com.ringwatch.cases.utils.PasswordHasher;
import com.ringwatch.contracts.domain.AnalystRole;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.contracts.utils.JwtTokenUtils;
import com.ringwatch.contracts.utils.JwtTokenUtils.TokenClaims;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthServiceImpl implements AuthService {

    public static final String DEFAULT_DEMO_PASSWORD = "RingWatch#2026";

    private final AnalystRepository analystRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordHasher passwordHasher;
    private final JwtTokenUtils jwtTokenUtils;
    private final CaseServiceProperties properties;
    private final Clock clock;

    public AuthServiceImpl(
            AnalystRepository analystRepository,
            RefreshTokenRepository refreshTokenRepository,
            AuditLogRepository auditLogRepository,
            PasswordHasher passwordHasher,
            JwtTokenUtils jwtTokenUtils,
            CaseServiceProperties properties,
            Clock clock
    ) {
        this.analystRepository = analystRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordHasher = passwordHasher;
        this.jwtTokenUtils = jwtTokenUtils;
        this.properties = properties;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void onReady() {
        if (Boolean.TRUE.equals(properties.seedDemoAnalysts())) {
            ensureDefaultAnalystsSeeded();
        }
    }

    @Override
    @Transactional
    public void ensureDefaultAnalystsSeeded() {
        Instant now = clock.instant();
        seedAnalystIfMissing("usr_analyst_01", "analyst@ringwatch.io", "Priya Sharma (Analyst)", AnalystRole.ANALYST, now);
        seedAnalystIfMissing("usr_lead_01", "lead@ringwatch.io", "Rahul Verma (Fraud Lead)", AnalystRole.LEAD, now);
        seedAnalystIfMissing("usr_admin_01", "admin@ringwatch.io", "Yashraj Admin", AnalystRole.ADMIN, now);
    }

    @Override
    @Transactional
    public AuthTokenResponse login(LoginRequest request) {
        if (Boolean.TRUE.equals(properties.seedDemoAnalysts()) && analystRepository.count() == 0) {
            ensureDefaultAnalystsSeeded();
        }

        AnalystEntity analyst = analystRepository.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));

        if (!passwordHasher.matches(request.password(), analyst.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password");
        }

        Instant now = clock.instant();
        AuthTokenResponse response = issueTokenPair(analyst, now);
        appendAudit(analyst.getEmail(), analyst.getRole(), "AUTH_LOGIN", analyst.getId(), Map.of("email", analyst.getEmail()), now);
        return response;
    }

    @Override
    @Transactional
    public AuthTokenResponse refresh(RefreshTokenRequest request) {
        Instant now = clock.instant();
        TokenClaims claims;
        try {
            claims = jwtTokenUtils.verify(request.refreshToken(), now);
        } catch (IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid refresh token: " + ex.getMessage());
        }

        if (!claims.isRefreshToken()) {
            throw new UnauthorizedException("Provided token is not a refresh token");
        }

        RefreshTokenEntity stored = refreshTokenRepository.findById(claims.tokenId())
                .orElseThrow(() -> new UnauthorizedException("Refresh token not recognized"));

        if (stored.isRevoked() || !stored.getExpiresAt().isAfter(now)) {
            throw new UnauthorizedException("Refresh token has been revoked or expired");
        }

        // Rotate refresh token: revoke old token immediately
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        AnalystEntity analyst = analystRepository.findById(claims.subject())
                .orElseThrow(() -> new UnauthorizedException("Analyst account not found"));

        AuthTokenResponse response = issueTokenPair(analyst, now);
        appendAudit(
                analyst.getEmail(),
                analyst.getRole(),
                "AUTH_REFRESH",
                analyst.getId(),
                Map.of("rotatedFromTokenId", claims.tokenId()),
                now
        );
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public AnalystProfileResponse getProfile(TokenClaims claims) {
        AnalystEntity analyst = analystRepository.findById(claims.subject())
                .orElseThrow(() -> new UnauthorizedException("Analyst account not found"));
        return toProfile(analyst);
    }

    private AuthTokenResponse issueTokenPair(AnalystEntity analyst, Instant now) {
        String accessToken = jwtTokenUtils.issueAccessToken(
                analyst.getId(),
                analyst.getEmail(),
                analyst.getRole(),
                now,
                properties.accessTokenTtlSeconds()
        );
        String refreshTokenId = "rt_" + UUID.randomUUID();
        String refreshToken = jwtTokenUtils.issueRefreshToken(
                analyst.getId(),
                analyst.getEmail(),
                analyst.getRole(),
                refreshTokenId,
                now,
                properties.refreshTokenTtlSeconds()
        );

        refreshTokenRepository.save(new RefreshTokenEntity(
                refreshTokenId,
                analyst.getId(),
                now.plusSeconds(properties.refreshTokenTtlSeconds()),
                false,
                now
        ));

        return new AuthTokenResponse(
                accessToken,
                refreshToken,
                "Bearer",
                properties.accessTokenTtlSeconds(),
                toProfile(analyst)
        );
    }

    private void seedAnalystIfMissing(
            String id,
            String email,
            String displayName,
            AnalystRole role,
            Instant now
    ) {
        String normalizedEmail = email.toLowerCase(Locale.ROOT);
        if (analystRepository.findByEmailIgnoreCase(normalizedEmail).isEmpty()) {
            analystRepository.save(new AnalystEntity(
                    id,
                    normalizedEmail,
                    displayName,
                    passwordHasher.hash(DEFAULT_DEMO_PASSWORD),
                    role,
                    now
            ));
        }
    }

    private static AnalystProfileResponse toProfile(AnalystEntity analyst) {
        return new AnalystProfileResponse(
                analyst.getId(),
                analyst.getEmail(),
                analyst.getDisplayName(),
                analyst.getRole(),
                analyst.getCreatedAt()
        );
    }

    private void appendAudit(
            String actor,
            AnalystRole role,
            String action,
            String target,
            Map<String, Object> details,
            Instant now
    ) {
        try {
            String json = ContractsJson.mapper().writeValueAsString(details);
            auditLogRepository.save(new AuditLogEntity(actor, role, action, target, json, now));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize audit log details", ex);
        }
    }
}


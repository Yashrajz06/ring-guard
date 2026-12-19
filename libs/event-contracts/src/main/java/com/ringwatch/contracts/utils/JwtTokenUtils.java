package com.ringwatch.contracts.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.ringwatch.contracts.domain.AnalystRole;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * RFC 7519 HS256 JWT token issuer and verifier shared by Case Service and API Gateway (spec §10, §12).
 */
public final class JwtTokenUtils {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final String HEADER_JSON = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private static final String HEADER_B64 = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(HEADER_JSON.getBytes(StandardCharsets.UTF_8));

    public record TokenClaims(
            String subject,
            String email,
            AnalystRole role,
            String tokenType,
            String tokenId,
            Instant issuedAt,
            Instant expiresAt
    ) {
        public boolean isAccessToken() {
            return "access".equals(tokenType);
        }

        public boolean isRefreshToken() {
            return "refresh".equals(tokenType);
        }
    }

    private final SecretKeySpec secretKey;

    public JwtTokenUtils(String secret) {
        Objects.requireNonNull(secret, "secret");
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("JWT signing secret must be at least 32 bytes");
        }
        this.secretKey = new SecretKeySpec(bytes, HMAC_ALG);
    }

    public String issueAccessToken(String analystId, String email, AnalystRole role, Instant now, long ttlSeconds) {
        return issueToken(analystId, email, role, "access", UUID.randomUUID().toString(), now, ttlSeconds);
    }

    public String issueRefreshToken(
            String analystId,
            String email,
            AnalystRole role,
            String tokenId,
            Instant now,
            long ttlSeconds
    ) {
        return issueToken(analystId, email, role, "refresh", tokenId, now, ttlSeconds);
    }

    public TokenClaims verify(String token, Instant now) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Missing JWT token");
        }
        String[] parts = token.trim().split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Malformed JWT token");
        }
        String signingInput = parts[0] + "." + parts[1];
        String expectedSig = sign(signingInput);
        if (!MessageDigest.isEqual(
                expectedSig.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Invalid JWT signature");
        }

        try {
            byte[] payloadBytes = Base64.getUrlDecoder().decode(parts[1]);
            JsonNode node = ContractsJson.mapper().readTree(payloadBytes);
            long expEpoch = node.path("exp").asLong(0L);
            Instant expiresAt = Instant.ofEpochSecond(expEpoch);
            if (!expiresAt.isAfter(now)) {
                throw new IllegalArgumentException("JWT token has expired");
            }
            return new TokenClaims(
                    node.path("sub").asText(),
                    node.path("email").asText(),
                    AnalystRole.valueOf(node.path("role").asText()),
                    node.path("typ").asText(),
                    node.path("jti").asText(),
                    Instant.ofEpochSecond(node.path("iat").asLong()),
                    expiresAt
            );
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid JWT claims payload", ex);
        }
    }

    private String issueToken(
            String analystId,
            String email,
            AnalystRole role,
            String tokenType,
            String tokenId,
            Instant now,
            long ttlSeconds
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", analystId);
        payload.put("email", email);
        payload.put("role", role.name());
        payload.put("typ", tokenType);
        payload.put("jti", tokenId);
        payload.put("iat", now.getEpochSecond());
        payload.put("exp", now.plusSeconds(ttlSeconds).getEpochSecond());

        try {
            byte[] jsonBytes = ContractsJson.mapper().writeValueAsBytes(payload);
            String payloadB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(jsonBytes);
            String signingInput = HEADER_B64 + "." + payloadB64;
            return signingInput + "." + sign(signingInput);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JWT payload", ex);
        }
    }

    private String sign(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(secretKey);
            byte[] sig = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("HmacSHA256 unavailable", ex);
        }
    }
}


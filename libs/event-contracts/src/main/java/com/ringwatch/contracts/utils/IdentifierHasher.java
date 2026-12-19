package com.ringwatch.contracts.utils;

import com.ringwatch.contracts.domain.EntityType;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * Keyed hashing of identifiers (spec §8.1, §12: "identifiers stored as salted hashes").
 * <p>
 * Uses HMAC-SHA256 with a secret key rather than a plain salted hash, so hashes of
 * low-entropy values (phone numbers, card numbers) cannot be brute-forced without the key.
 * The entity type is part of the MAC input, so the same raw string under two types
 * yields two different hashes.
 * <p>
 * Thread-safe: a fresh {@link Mac} is created per call (cheap relative to I/O).
 */
public final class IdentifierHasher {

    private static final String ALGORITHM = "HmacSHA256";
    private static final int MIN_KEY_BYTES = 32;

    private final SecretKeySpec key;

    public IdentifierHasher(byte[] secret) {
        Objects.requireNonNull(secret, "secret");
        if (secret.length < MIN_KEY_BYTES) {
            throw new IllegalArgumentException("Hashing secret must be at least " + MIN_KEY_BYTES + " bytes");
        }
        this.key = new SecretKeySpec(secret.clone(), ALGORITHM);
    }

    public static IdentifierHasher fromSecret(String secret) {
        return new IdentifierHasher(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** Returns a 64-char lowercase hex digest of {@code TYPE:normalized(raw)}. */
    public String hash(EntityType type, String raw) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(raw, "raw");
        String input = type.name() + ":" + normalize(type, raw);
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    /**
     * Canonicalizes raw values so trivially different spellings map to the same node.
     * Kept deliberately simple; no attempt at fuzzy matching.
     */
    static String normalize(EntityType type, String raw) {
        String v = raw.trim();
        return switch (type) {
            case EMAIL, DEVICE, ADDRESS -> v.toLowerCase(Locale.ROOT);
            case PHONE -> v.replaceAll("[\\s\\-().]", "");
            case CARD -> v.replaceAll("[\\s\\-]", "");
            case IP, ACCOUNT -> v;
        };
    }
}


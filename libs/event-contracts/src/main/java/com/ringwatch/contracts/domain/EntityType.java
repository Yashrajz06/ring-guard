package com.ringwatch.contracts.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Node types in the entity graph (spec §8.1).
 * <p>
 * {@link #ACCOUNT} is the hub; every other type is an <em>identifier</em> that an account used.
 * Edges always connect an ACCOUNT to an identifier.
 */
public enum EntityType {
    ACCOUNT,
    DEVICE,
    CARD,
    IP,
    PHONE,
    EMAIL,
    ADDRESS;

    public boolean isIdentifier() {
        return this != ACCOUNT;
    }

    /** Key used in the inbound {@code identifiers} map, e.g. {@code "device"}. */
    public String requestKey() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Resolve an inbound identifiers-map key. Returns empty for unknown keys or {@code "account"}. */
    public static Optional<EntityType> fromRequestKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return Arrays.stream(values())
                .filter(EntityType::isIdentifier)
                .filter(t -> t.requestKey().equalsIgnoreCase(key.trim()))
                .findFirst();
    }
}


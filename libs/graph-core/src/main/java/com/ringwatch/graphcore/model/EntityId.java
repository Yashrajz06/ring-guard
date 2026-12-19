package com.ringwatch.graphcore.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.exception.InvalidGraphOperationException;

import java.util.Comparator;
import java.util.Objects;

/**
 * Typed, canonical identifier for a vertex in the entity graph (e.g. {@code ACCOUNT:acc_8841}
 * or {@code DEVICE:ab12...}).
 * <p>
 * Serializes as a compact {@code "TYPE:value"} string so it works cleanly as both a JSON value
 * and a JSON map key in snapshots.
 */
public record EntityId(EntityType type, String value) implements Comparable<EntityId> {

    private static final Comparator<EntityId> ORDER =
            Comparator.comparing(EntityId::type).thenComparing(EntityId::value);

    public EntityId {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(value, "value");
        if (value.isBlank()) {
            throw new InvalidGraphOperationException("EntityId value must not be blank");
        }
    }

    public static EntityId account(String accountId) {
        return new EntityId(EntityType.ACCOUNT, accountId);
    }

    public static EntityId of(EntityType type, String value) {
        return new EntityId(type, value);
    }

    @JsonCreator
    public static EntityId parse(String canonical) {
        Objects.requireNonNull(canonical, "canonical");
        int colon = canonical.indexOf(':');
        if (colon <= 0 || colon == canonical.length() - 1) {
            throw new InvalidGraphOperationException("Invalid canonical EntityId: " + canonical);
        }
        EntityType type = EntityType.valueOf(canonical.substring(0, colon));
        String value = canonical.substring(colon + 1);
        return new EntityId(type, value);
    }

    public boolean isAccount() {
        return type == EntityType.ACCOUNT;
    }

    public boolean isIdentifier() {
        return type.isIdentifier();
    }

    @JsonValue
    public String canonical() {
        return type.name() + ":" + value;
    }

    @Override
    public int compareTo(EntityId other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        return canonical();
    }
}


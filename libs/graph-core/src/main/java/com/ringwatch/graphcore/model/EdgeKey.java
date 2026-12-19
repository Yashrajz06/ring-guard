package com.ringwatch.graphcore.model;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.graphcore.exception.InvalidGraphOperationException;

import java.util.Comparator;
import java.util.Objects;

/**
 * Canonical bipartite edge key connecting an {@code ACCOUNT} node to an identifier node (spec §8.1).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record EdgeKey(EntityId account, EntityId identifier) implements Comparable<EdgeKey> {

    private static final Comparator<EdgeKey> ORDER =
            Comparator.comparing(EdgeKey::account).thenComparing(EdgeKey::identifier);

    public EdgeKey {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(identifier, "identifier");
        if (!account.isAccount()) {
            throw new InvalidGraphOperationException("Edge account endpoint must be ACCOUNT, got " + account);
        }
        if (!identifier.isIdentifier()) {
            throw new InvalidGraphOperationException("Edge identifier endpoint must not be ACCOUNT, got " + identifier);
        }
    }

    public static EdgeKey of(String accountId, EntityId identifier) {
        return new EdgeKey(EntityId.account(accountId), identifier);
    }

    /** Given one endpoint of this edge, returns the opposite endpoint. */
    public EntityId otherEndpoint(EntityId endpoint) {
        if (account.equals(endpoint)) {
            return identifier;
        }
        if (identifier.equals(endpoint)) {
            return account;
        }
        throw new InvalidGraphOperationException("Node " + endpoint + " is not an endpoint of edge " + this);
    }

    @Override
    public int compareTo(EdgeKey other) {
        return ORDER.compare(this, other);
    }
}


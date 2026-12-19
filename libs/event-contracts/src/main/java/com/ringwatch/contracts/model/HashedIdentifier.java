package com.ringwatch.contracts.model;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.ringwatch.contracts.domain.EntityType;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.util.Objects;

/**
 * An identifier after hashing. Raw values never leave the Ingestion Service.
 *
 * @param type identifier type (never {@link EntityType#ACCOUNT})
 * @param hash hex HMAC-SHA256 produced by {@link com.ringwatch.contracts.utils.IdentifierHasher}
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record HashedIdentifier(EntityType type, String hash) {

    public HashedIdentifier {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(hash, "hash");
        if (!type.isIdentifier()) {
            throw new IllegalArgumentException("ACCOUNT is not an identifier type");
        }
    }
}


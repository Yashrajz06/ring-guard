package com.ringwatch.contracts.utils;

import com.ringwatch.contracts.domain.EntityType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdentifierHasherTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-0123";
    private final IdentifierHasher hasher = IdentifierHasher.fromSecret(SECRET);

    @Test
    void isDeterministic() {
        assertThat(hasher.hash(EntityType.DEVICE, "dev_a91f"))
                .isEqualTo(hasher.hash(EntityType.DEVICE, "dev_a91f"))
                .hasSize(64)
                .matches("[0-9a-f]{64}");
    }

    @Test
    void normalizesEquivalentSpellings() {
        assertThat(hasher.hash(EntityType.EMAIL, "  User@Example.com "))
                .isEqualTo(hasher.hash(EntityType.EMAIL, "user@example.com"));
        assertThat(hasher.hash(EntityType.PHONE, "+91 (000) 000-0000"))
                .isEqualTo(hasher.hash(EntityType.PHONE, "+910000000000"));
        assertThat(hasher.hash(EntityType.CARD, "4111 1111-1111 1111"))
                .isEqualTo(hasher.hash(EntityType.CARD, "4111111111111111"));
    }

    @Test
    void typeIsPartOfTheHash() {
        assertThat(hasher.hash(EntityType.DEVICE, "abc"))
                .isNotEqualTo(hasher.hash(EntityType.PHONE, "abc"));
    }

    @Test
    void differentSecretsGiveDifferentHashes() {
        var other = IdentifierHasher.fromSecret("another-secret-another-secret-another-1");
        assertThat(other.hash(EntityType.CARD, "card_77c2"))
                .isNotEqualTo(hasher.hash(EntityType.CARD, "card_77c2"));
    }

    @Test
    void rejectsShortSecrets() {
        assertThatThrownBy(() -> IdentifierHasher.fromSecret("short"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}


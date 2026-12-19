package com.ringwatch.contracts.domain;

/**
 * Role-based access control tiers for RingWatch analysts and operators (spec §6.4, §10, §12).
 * Hierarchy: {@code ADMIN > LEAD > ANALYST}.
 */
public enum AnalystRole {
    ANALYST(1),
    LEAD(2),
    ADMIN(3);

    private final int level;

    AnalystRole(int level) {
        this.level = level;
    }

    public boolean PopulatesAtLeast(AnalystRole required) {
        return this.level >= required.level;
    }

    public boolean hasPrivilegeOf(AnalystRole required) {
        return this.level >= required.level;
    }
}


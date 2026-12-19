package com.ringwatch.graphcore.service.impl;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.domain.EdgeStrength;
import com.ringwatch.graphcore.service.EdgeWeightCalculator;

import java.util.Objects;

/**
 * Default IDF-inspired edge weighting calculator (spec §8.2):
 * <pre>
 *   weight(edge) = base(type) * ln( max(N_accounts, minAccountPopulation) / (1 + degree(identifier)) )
 * </pre>
 */
public final class IdfEdgeWeightCalculator implements EdgeWeightCalculator {

    private final GraphConfig config;

    public IdfEdgeWeightCalculator(GraphConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    @Override
    public boolean isSupernode(EntityType identifierType, int identifierDegree) {
        validateIdentifier(identifierType, identifierDegree);
        return identifierDegree > config.supernodeDegreeCap();
    }

    @Override
    public double computeWeight(EntityType identifierType, int identifierDegree, int activeAccountCount) {
        validateIdentifier(identifierType, identifierDegree);
        if (activeAccountCount < 0) {
            throw new IllegalArgumentException("activeAccountCount must be >= 0");
        }
        int effectiveAccounts = Math.max(activeAccountCount, config.minAccountPopulation());
        double ratio = (double) effectiveAccounts / (1.0 + identifierDegree);
        if (ratio <= 1.0) {
            return 0.0;
        }
        return config.baseWeight(identifierType) * Math.log(ratio);
    }

    @Override
    public EdgeStrength classify(EntityType identifierType, int identifierDegree, double weight) {
        if (isSupernode(identifierType, identifierDegree)) {
            return EdgeStrength.SUPPORTING;
        }
        return weight >= config.mergeThreshold() ? EdgeStrength.STRONG : EdgeStrength.SUPPORTING;
    }

    private static void validateIdentifier(EntityType type, int degree) {
        Objects.requireNonNull(type, "identifierType");
        if (!type.isIdentifier()) {
            throw new IllegalArgumentException("Expected an identifier EntityType, got " + type);
        }
        if (degree < 0) {
            throw new IllegalArgumentException("identifierDegree must be >= 0");
        }
    }
}


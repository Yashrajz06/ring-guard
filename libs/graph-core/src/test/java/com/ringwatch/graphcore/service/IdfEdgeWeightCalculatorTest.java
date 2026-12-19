package com.ringwatch.graphcore.service;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.domain.EdgeStrength;
import com.ringwatch.graphcore.service.impl.IdfEdgeWeightCalculator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IdfEdgeWeightCalculatorTest {

    private final GraphConfig config = GraphConfig.defaults();
    private final IdfEdgeWeightCalculator calc = new IdfEdgeWeightCalculator(config);

    @Test
    void rareDeviceOutweighsSharedIpAndMergesClusters() {
        double deviceWeight = calc.computeWeight(EntityType.DEVICE, 2, 5_000);
        double ipWeight = calc.computeWeight(EntityType.IP, 2, 5_000);

        assertThat(deviceWeight).isGreaterThan(config.mergeThreshold());
        assertThat(calc.classify(EntityType.DEVICE, 2, deviceWeight)).isEqualTo(EdgeStrength.STRONG);

        assertThat(ipWeight).isLessThan(config.mergeThreshold());
        assertThat(calc.classify(EntityType.IP, 2, ipWeight)).isEqualTo(EdgeStrength.SUPPORTING);
    }

    @Test
    void weightDecreasesMonotonicallyWithIdentifierDegree() {
        double deg1 = calc.computeWeight(EntityType.CARD, 1, 10_000);
        double deg5 = calc.computeWeight(EntityType.CARD, 5, 10_000);
        double deg30 = calc.computeWeight(EntityType.CARD, 30, 10_000);

        assertThat(deg1).isGreaterThan(deg5);
        assertThat(deg5).isGreaterThan(deg30);
    }

    @Test
    void degreeAboveSupernodeCapForcesSupportingStrength() {
        int overCap = config.supernodeDegreeCap() + 1;
        double weight = calc.computeWeight(EntityType.DEVICE, overCap, 100_000);

        assertThat(calc.isSupernode(EntityType.DEVICE, overCap)).isTrue();
        assertThat(weight).isGreaterThan(config.mergeThreshold());
        assertThat(calc.classify(EntityType.DEVICE, overCap, weight)).isEqualTo(EdgeStrength.SUPPORTING);
    }

    @Test
    void naiveConfigTreatsIpAsStrongEdge() {
        var naiveCalc = new IdfEdgeWeightCalculator(GraphConfig.naive());
        double ipWeight = naiveCalc.computeWeight(EntityType.IP, 200, 1_000);

        assertThat(naiveCalc.isSupernode(EntityType.IP, 200)).isFalse();
        assertThat(naiveCalc.classify(EntityType.IP, 200, ipWeight)).isEqualTo(EdgeStrength.STRONG);
    }
}


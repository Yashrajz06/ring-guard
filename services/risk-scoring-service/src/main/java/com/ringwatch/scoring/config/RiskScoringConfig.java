package com.ringwatch.scoring.config;

import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.graphcore.config.PropagationConfig;
import com.ringwatch.graphcore.service.RiskPropagator;
import com.ringwatch.graphcore.service.impl.BoundedRiskPropagator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

import java.time.Clock;

@Configuration
@EnableScheduling
public class RiskScoringConfig {

    @Bean
    public Clock scoringClock() {
        return Clock.systemUTC();
    }

    @Bean
    public IdentifierHasher scoringIdentifierHasher(RiskScoringProperties properties) {
        return IdentifierHasher.fromSecret(properties.hashSecret());
    }

    @Bean
    public PropagationConfig propagationConfig(RiskScoringProperties properties) {
        return new PropagationConfig(
                properties.propagationMaxDepth(),
                properties.propagationDecay(),
                properties.weightNormalizationCap()
        );
    }

    @Bean
    public RiskPropagator riskPropagator(PropagationConfig propagationConfig) {
        return new BoundedRiskPropagator(propagationConfig);
    }

    @Bean
    public RestClient graphBuilderRestClient(RiskScoringProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.graphBuilderBaseUrl())
                .build();
    }
}


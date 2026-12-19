package com.ringwatch.graphbuilder.config;

import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.graphcore.config.GraphConfig;
import com.ringwatch.graphcore.service.FraudGraphEngine;
import com.ringwatch.graphcore.service.impl.InMemoryFraudGraphEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.Duration;

@Configuration
@EnableScheduling
public class GraphBuilderConfig {

    @Bean
    public Clock graphClock() {
        return Clock.systemUTC();
    }

    @Bean
    public IdentifierHasher identifierHasher(GraphBuilderProperties properties) {
        return IdentifierHasher.fromSecret(properties.hashSecret());
    }

    @Bean
    public GraphConfig graphConfig(GraphBuilderProperties props) {
        return new GraphConfig(
                GraphConfig.defaultBaseWeights(),
                props.minAccountPopulation(),
                props.supernodeDegreeCap(),
                props.mergeThreshold(),
                Duration.ofDays(props.edgeExpiryDays()),
                Duration.ofMinutes(props.allowedLatenessMinutes()),
                props.minAccountsForCluster(),
                props.dedupeWindowSize()
        );
    }

    @Bean
    public FraudGraphEngine fraudGraphEngine(GraphConfig graphConfig) {
        return new InMemoryFraudGraphEngine(graphConfig);
    }
}

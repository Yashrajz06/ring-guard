package com.ringwatch.gateway.config;

import com.ringwatch.contracts.utils.JwtTokenUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Clock;

@Configuration
public class GatewayConfig {

    @Bean
    public Clock gatewayClock() {
        return Clock.systemUTC();
    }

    @Bean
    public JwtTokenUtils gatewayJwtTokenUtils(GatewayProperties properties) {
        return new JwtTokenUtils(properties.jwtSecret());
    }

    @Bean
    public RestClient gatewayRestClient() {
        return RestClient.builder().build();
    }
}


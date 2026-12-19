package com.ringwatch.cases.config;

import com.ringwatch.cases.utils.PasswordHasher;
import com.ringwatch.contracts.utils.JwtTokenUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@Configuration
@EnableScheduling
public class CaseServiceConfig {

    @Bean
    public Clock caseClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PasswordHasher passwordHasher() {
        return new PasswordHasher();
    }

    @Bean
    public JwtTokenUtils jwtTokenUtils(CaseServiceProperties properties) {
        return new JwtTokenUtils(properties.jwtSecret());
    }
}


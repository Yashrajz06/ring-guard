package com.ringwatch.ingestion.config;

import com.ringwatch.contracts.utils.IdentifierHasher;
import com.ringwatch.ingestion.domain.OutboxStatus;
import com.ringwatch.ingestion.repository.OutboxMessageRepository;
import com.ringwatch.ingestion.service.RateLimiterService;
import com.ringwatch.ingestion.utils.PayloadGuardFilter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@Configuration
public class IngestionConfig {

    @Bean
    public Clock ingestionClock() {
        return Clock.systemUTC();
    }

    @Bean
    public IdentifierHasher identifierHasher(IngestionProperties properties) {
        return IdentifierHasher.fromSecret(properties.hashSecret());
    }

    @Bean
    public FilterRegistrationBean<PayloadGuardFilter> payloadGuardFilterRegistration(
            IngestionProperties properties,
            RateLimiterService rateLimiterService
    ) {
        FilterRegistrationBean<PayloadGuardFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new PayloadGuardFilter(properties.maxPayloadBytes(), rateLimiterService));
        registration.addUrlPatterns("/v1/events", "/v1/events/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }

    @Bean
    public Gauge pendingOutboxGauge(OutboxMessageRepository outboxRepository, MeterRegistry registry) {
        return Gauge.builder("ringwatch.ingestion.outbox.pending",
                        () -> outboxRepository.countByStatus(OutboxStatus.PENDING))
                .description("Unpublished rows waiting in the transactional outbox")
                .register(registry);
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(
            prefix = "ringwatch.ingestion.outbox",
            name = "scheduling-enabled",
            havingValue = "true",
            matchIfMissing = true
    )
    static class OutboxSchedulingConfig {
    }
}


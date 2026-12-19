package com.ringwatch.graphbuilder.service.impl;

import com.ringwatch.graphbuilder.config.GraphBuilderProperties;
import com.ringwatch.graphbuilder.service.ClusterOutboxRelayService;
import com.ringwatch.graphbuilder.service.GraphCoordinatorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * Coordinates cold-start hydration from PostgreSQL, periodic connected-components rebuilds for
 * 30-day edge expiry, and scheduled transactional outbox relay to {@code rw.clusters.changed}
 * (spec §6.2, §7, §8.3).
 */
@Service
public class ScheduledGraphMaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(ScheduledGraphMaintenanceService.class);

    private final GraphCoordinatorService coordinatorService;
    private final ClusterOutboxRelayService outboxRelayService;
    private final GraphBuilderProperties properties;
    private final Clock clock;

    public ScheduledGraphMaintenanceService(
            GraphCoordinatorService coordinatorService,
            ClusterOutboxRelayService outboxRelayService,
            GraphBuilderProperties properties,
            Clock clock
    ) {
        this.coordinatorService = coordinatorService;
        this.outboxRelayService = outboxRelayService;
        this.properties = properties;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (Boolean.TRUE.equals(properties.hydrateOnStartup())) {
            boolean hydrated = coordinatorService.hydrateFromDatabase();
            if (hydrated) {
                log.info("Hydrated in-memory graph state from PostgreSQL rw_graph on startup");
            }
        }
    }

    @Scheduled(fixedDelayString = "${ringwatch.graph.outbox-poll-interval-ms:200}")
    public void pollClusterOutbox() {
        if (Boolean.TRUE.equals(properties.outboxRelayEnabled())) {
            outboxRelayService.relayPendingChanges();
        }
    }

    @Scheduled(
            initialDelayString = "${ringwatch.graph.rebuild-interval-ms:300000}",
            fixedDelayString = "${ringwatch.graph.rebuild-interval-ms:300000}"
    )
    public void runPeriodicExpiryRebuild() {
        if (Boolean.TRUE.equals(properties.scheduledRebuildEnabled())) {
            coordinatorService.triggerRebuild(clock.instant());
        }
    }
}


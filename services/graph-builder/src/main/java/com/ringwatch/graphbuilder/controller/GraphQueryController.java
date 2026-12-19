package com.ringwatch.graphbuilder.controller;

import com.ringwatch.contracts.domain.EntityType;
import com.ringwatch.graphbuilder.request.TriggerRebuildRequest;
import com.ringwatch.graphbuilder.response.ClusterDetailResponse;
import com.ringwatch.graphbuilder.response.ClusterSummaryResponse;
import com.ringwatch.graphbuilder.response.EntityNeighborhoodResponse;
import com.ringwatch.graphbuilder.response.GraphStatsResponse;
import com.ringwatch.graphbuilder.response.PageResponse;
import com.ringwatch.graphbuilder.response.RebuildResponse;
import com.ringwatch.graphbuilder.response.SnapshotMetadataResponse;
import com.ringwatch.graphbuilder.response.SubgraphResponse;
import com.ringwatch.graphbuilder.service.GraphCoordinatorService;
import com.ringwatch.graphbuilder.utils.CorrelationIdUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Versioned REST API for graph & cluster inspection (spec §10).
 */
@RestController
@RequestMapping("/v1")
public class GraphQueryController {

    private final GraphCoordinatorService coordinatorService;

    public GraphQueryController(GraphCoordinatorService coordinatorService) {
        this.coordinatorService = coordinatorService;
    }

    @GetMapping("/clusters")
    public ResponseEntity<PageResponse<ClusterSummaryResponse>> listClusters(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "minAccounts", required = false) Integer minAccounts,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.listClusters(page, size, minAccounts));
    }

    @GetMapping("/clusters/{id}")
    public ResponseEntity<ClusterDetailResponse> getClusterDetail(
            @PathVariable("id") String clusterId,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.getClusterDetail(clusterId));
    }

    @GetMapping("/clusters/{id}/graph")
    public ResponseEntity<SubgraphResponse> getClusterSubgraph(
            @PathVariable("id") String clusterId,
            @RequestParam(name = "maxNodes", required = false) Integer maxNodes,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.getClusterSubgraph(clusterId, maxNodes));
    }

    @GetMapping("/entities/{type}/{identifier}")
    public ResponseEntity<EntityNeighborhoodResponse> getEntityNeighborhood(
            @PathVariable("type") String rawType,
            @PathVariable("identifier") String identifier,
            @RequestParam(name = "raw", defaultValue = "false") boolean raw,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        EntityType entityType = parseEntityType(rawType);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.getEntityNeighborhood(entityType, identifier, raw));
    }

    @GetMapping("/graph/stats")
    public ResponseEntity<GraphStatsResponse> getStats(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.getStats());
    }

    @PostMapping("/graph/rebuild")
    public ResponseEntity<RebuildResponse> triggerRebuild(
            @RequestBody(required = false) TriggerRebuildRequest body,
            HttpServletRequest request
    ) {
        String cid = CorrelationIdUtils.resolve(request);
        Instant refTime = body != null ? body.referenceTime() : null;
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.triggerRebuild(refTime));
    }

    @PostMapping("/graph/hydrate")
    public ResponseEntity<GraphStatsResponse> hydrateFromDatabase(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        coordinatorService.hydrateFromDatabase();
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.getStats());
    }

    @PostMapping("/graph/snapshots")
    public ResponseEntity<SnapshotMetadataResponse> createSnapshot(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.createSnapshot());
    }

    @PostMapping("/graph/snapshots/restore")
    public ResponseEntity<SnapshotMetadataResponse> restoreLatestSnapshot(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.restoreLatestSnapshot());
    }

    @GetMapping("/graph/snapshots")
    public ResponseEntity<List<SnapshotMetadataResponse>> listSnapshots(HttpServletRequest request) {
        String cid = CorrelationIdUtils.resolve(request);
        return ResponseEntity.ok()
                .header(CorrelationIdUtils.HEADER_NAME, cid)
                .body(coordinatorService.listSnapshots());
    }

    private static EntityType parseEntityType(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            throw new IllegalArgumentException("Entity type must not be blank");
        }
        try {
            return EntityType.valueOf(rawType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported entity type: " + rawType);
        }
    }
}

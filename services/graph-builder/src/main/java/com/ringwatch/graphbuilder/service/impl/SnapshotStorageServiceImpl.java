package com.ringwatch.graphbuilder.service.impl;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.ringwatch.contracts.utils.ContractsJson;
import com.ringwatch.graphbuilder.model.SnapshotRecordEntity;
import com.ringwatch.graphbuilder.repository.SnapshotRecordRepository;
import com.ringwatch.graphbuilder.response.SnapshotMetadataResponse;
import com.ringwatch.graphbuilder.service.SnapshotStorageService;
import com.ringwatch.graphbuilder.utils.AccountActivityTracker.AccountActivityView;
import com.ringwatch.graphcore.model.GraphSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persists full point-in-time {@link GraphSnapshot} blobs (nodes, edges, union-find parents,
 * recent event IDs, Kafka offset, and behavioral counters) to S3-compatible object paths and
 * records metadata in PostgreSQL {@code snapshots} table (spec §8.8).
 */
@Service
public class SnapshotStorageServiceImpl implements SnapshotStorageService {

    private static final Logger log = LoggerFactory.getLogger(SnapshotStorageServiceImpl.class);

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record SnapshotArchiveEnvelope(
            long kafkaOffset,
            Instant exportedAt,
            GraphSnapshot snapshot,
            List<AccountActivityView> accountActivities
    ) {
    }

    private final SnapshotRecordRepository snapshotRepository;
    private final Path snapshotDir;
    private final Clock clock;

    public SnapshotStorageServiceImpl(
            SnapshotRecordRepository snapshotRepository,
            @Value("${ringwatch.graph.snapshot-dir:/tmp/ringwatch-snapshots}") String snapshotDirPath,
            Clock clock
    ) {
        this.snapshotRepository = snapshotRepository;
        this.snapshotDir = Path.of(snapshotDirPath);
        this.clock = clock;
    }

    @Override
    @Transactional
    public SnapshotMetadataResponse saveSnapshot(
            GraphSnapshot snapshot,
            List<AccountActivityView> accountActivities,
            long kafkaOffset
    ) {
        long startNanos = System.nanoTime();
        Instant now = clock.instant();
        String fileName = String.format(
                "snap_v%d_off%d_%d.json",
                snapshot.graphVersion(),
                kafkaOffset,
                now.toEpochMilli()
        );
        String s3Key = "s3://ringwatch-snapshots/snapshots/" + fileName;

        try {
            Files.createDirectories(snapshotDir);
            Path targetFile = snapshotDir.resolve(fileName);
            SnapshotArchiveEnvelope envelope = new SnapshotArchiveEnvelope(
                    kafkaOffset,
                    now,
                    snapshot,
                    accountActivities
            );
            byte[] bytes = ContractsJson.mapper().writeValueAsBytes(envelope);
            Files.write(targetFile, bytes);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to write snapshot blob " + fileName, ex);
        }

        SnapshotRecordEntity entity = new SnapshotRecordEntity(
                s3Key,
                kafkaOffset,
                snapshot.graphVersion(),
                snapshot.nodes().size(),
                snapshot.edges().size(),
                snapshot.clusters().size(),
                now
        );
        entity = snapshotRepository.save(entity);
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;

        log.info(
                "[RINGWATCH-SNAPSHOT-SAVED] id={} s3Key={} kafkaOffset={} graphVersion={} nodes={} edges={} clusters={} durationMs={}",
                entity.getId(),
                s3Key,
                kafkaOffset,
                snapshot.graphVersion(),
                snapshot.nodes().size(),
                snapshot.edges().size(),
                snapshot.clusters().size(),
                durationMs
        );

        return new SnapshotMetadataResponse(
                entity.getId(),
                entity.getS3Key(),
                entity.getKafkaOffset(),
                entity.getGraphVersion(),
                entity.getNodeCount(),
                entity.getEdgeCount(),
                entity.getClusterCount(),
                durationMs,
                entity.getCreatedAt()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredSnapshotBundle> loadLatestSnapshot() {
        long startNanos = System.nanoTime();
        Optional<SnapshotRecordEntity> latestOpt = snapshotRepository.findTopByOrderByCreatedAtDescIdDesc();
        if (latestOpt.isEmpty()) {
            return Optional.empty();
        }

        SnapshotRecordEntity rec = latestOpt.get();
        String fileName = rec.getS3Key().substring(rec.getS3Key().lastIndexOf('/') + 1);
        Path sourceFile = snapshotDir.resolve(fileName);
        if (!Files.exists(sourceFile)) {
            log.warn("Snapshot blob file {} referenced by DB record id={} does not exist", sourceFile, rec.getId());
            return Optional.empty();
        }

        try {
            byte[] bytes = Files.readAllBytes(sourceFile);
            SnapshotArchiveEnvelope envelope =
                    ContractsJson.mapper().readValue(bytes, SnapshotArchiveEnvelope.class);
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;

            log.info(
                    "[RINGWATCH-SNAPSHOT-RESTORED] id={} s3Key={} kafkaOffset={} graphVersion={} recoveryDurationMs={}",
                    rec.getId(),
                    rec.getS3Key(),
                    rec.getKafkaOffset(),
                    rec.getGraphVersion(),
                    durationMs
            );

            return Optional.of(new StoredSnapshotBundle(
                    rec.getId(),
                    rec.getS3Key(),
                    rec.getKafkaOffset(),
                    envelope.snapshot(),
                    envelope.accountActivities(),
                    durationMs,
                    rec.getCreatedAt()
            ));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read snapshot blob " + sourceFile, ex);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<SnapshotMetadataResponse> listSnapshots() {
        return snapshotRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(r -> new SnapshotMetadataResponse(
                        r.getId(),
                        r.getS3Key(),
                        r.getKafkaOffset(),
                        r.getGraphVersion(),
                        r.getNodeCount(),
                        r.getEdgeCount(),
                        r.getClusterCount(),
                        0L,
                        r.getCreatedAt()
                ))
                .toList();
    }
}


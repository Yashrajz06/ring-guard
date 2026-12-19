package com.ringwatch.ingestion.service.impl;

import com.ringwatch.ingestion.config.IngestionProperties;
import com.ringwatch.ingestion.model.OutboxMessageEntity;
import com.ringwatch.ingestion.service.EventArchiveService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Local hourly NDJSON batch archiver for development; swapped for S3 object upload in cloud profile.
 */
@Service
public class LocalFileEventArchiveService implements EventArchiveService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileEventArchiveService.class);
    private static final DateTimeFormatter HOUR_BUCKET =
            DateTimeFormatter.ofPattern("yyyy-MM-dd-HH").withZone(ZoneOffset.UTC);

    private final IngestionProperties properties;

    public LocalFileEventArchiveService(IngestionProperties properties) {
        this.properties = properties;
    }

    @Override
    public void archiveBatch(List<OutboxMessageEntity> publishedMessages) {
        if (!properties.archive().enabled() || publishedMessages.isEmpty()) {
            return;
        }
        try {
            Path dir = Path.of(properties.archive().directory());
            Files.createDirectories(dir);
            String bucket = HOUR_BUCKET.format(publishedMessages.getFirst().getCreatedAt());
            Path file = dir.resolve("events-" + bucket + ".ndjson");

            StringBuilder sb = new StringBuilder(publishedMessages.size() * 256);
            for (OutboxMessageEntity msg : publishedMessages) {
                sb.append(msg.getPayloadJson()).append('\n');
            }
            Files.writeString(
                    file,
                    sb.toString(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException e) {
            log.warn("Failed to append {} events to local archive: {}", publishedMessages.size(), e.getMessage());
        }
    }
}


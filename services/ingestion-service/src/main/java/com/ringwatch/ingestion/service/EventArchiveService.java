package com.ringwatch.ingestion.service;

import com.ringwatch.ingestion.model.OutboxMessageEntity;

import java.util.List;

/**
 * Archives accepted events in batches for audit/replay retention (spec §6.1, §9).
 */
public interface EventArchiveService {

    void archiveBatch(List<OutboxMessageEntity> publishedMessages);
}


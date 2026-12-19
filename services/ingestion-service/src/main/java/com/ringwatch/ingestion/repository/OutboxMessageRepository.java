package com.ringwatch.ingestion.repository;

import com.ringwatch.ingestion.domain.OutboxStatus;
import com.ringwatch.ingestion.model.OutboxMessageEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OutboxMessageRepository extends JpaRepository<OutboxMessageEntity, Long> {

    List<OutboxMessageEntity> findByStatusOrderByIdAsc(OutboxStatus status, Pageable pageable);

    Optional<OutboxMessageEntity> findByEventId(String eventId);

    long countByStatus(OutboxStatus status);
}

